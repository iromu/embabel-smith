/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.embabel.agent.a2a.server.A2ARequestHandler;
import io.a2a.spec.Artifact;
import io.a2a.spec.CancelTaskRequest;
import io.a2a.spec.CancelTaskResponse;
import io.a2a.spec.GetTaskRequest;
import io.a2a.spec.GetTaskResponse;
import io.a2a.spec.InternalError;
import io.a2a.spec.InvalidRequestError;
import io.a2a.spec.JSONRPCError;
import io.a2a.spec.JSONRPCErrorResponse;
import io.a2a.spec.JSONRPCResponse;
import io.a2a.spec.Message;
import io.a2a.spec.MessageSendParams;
import io.a2a.spec.NonStreamingJSONRPCRequest;
import io.a2a.spec.SendMessageRequest;
import io.a2a.spec.SendMessageResponse;
import io.a2a.spec.SendStreamingMessageRequest;
import io.a2a.spec.SendStreamingMessageResponse;
import io.a2a.spec.StreamingJSONRPCRequest;
import io.a2a.spec.Task;
import io.a2a.spec.TaskArtifactUpdateEvent;
import io.a2a.spec.TaskIdParams;
import io.a2a.spec.TaskNotFoundError;
import io.a2a.spec.TaskQueryParams;
import io.a2a.spec.TaskState;
import io.a2a.spec.TaskStatus;
import io.a2a.spec.TaskStatusUpdateEvent;
import io.a2a.spec.TextPart;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.AgentSpecRunService.RunResult;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.iromu.embabel.smith.trace.TraceStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

// Runs are synchronous, so every served task is already terminal when it is reported.
public class RunBackedA2ARequestHandler implements A2ARequestHandler {

	/** The message-send metadata key naming the goal to run. */
	public static final String GOAL_KEY = "goal";

	/** The message-send metadata key naming the planner to run it with. */
	public static final String PLANNER_KEY = "planner";

	private static final String ARTIFACT_NAME = "output";

	/**
	 * A GOAP run makes model calls and can take tens of seconds; the stream outlives
	 * that.
	 */
	private static final long STREAM_TIMEOUT_MILLIS = 10 * 60 * 1000L;

	private static final Logger log = LoggerFactory.getLogger(RunBackedA2ARequestHandler.class);

	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	private final AgentSpecRunService runService;

	private final TraceStore traceStore;

	private final String sourceUri;

	private final TrustTier tier;

	public RunBackedA2ARequestHandler(AgentSpecRunService runService, TraceStore traceStore, String sourceUri,
			TrustTier tier) {
		this.runService = runService;
		this.traceStore = traceStore;
		this.sourceUri = sourceUri;
		this.tier = tier;
	}

	@Override
	public JSONRPCResponse<?> handleJsonRpc(NonStreamingJSONRPCRequest<?> request) {
		if (request instanceof SendMessageRequest send) {
			return messageSend(send);
		}
		if (request instanceof GetTaskRequest get) {
			return tasksGet(get);
		}
		if (request instanceof CancelTaskRequest cancel) {
			return tasksCancel(cancel);
		}
		return new JSONRPCErrorResponse(request.getId(),
				new InvalidRequestError("Unsupported A2A method: " + request.getMethod()));
	}

	/**
	 * Emits only what the run produced: no invented WORKING events, since the run reports
	 * no progress mid-run.
	 */
	@Override
	public SseEmitter handleJsonRpcStream(StreamingJSONRPCRequest<?> request) {
		if (!(request instanceof SendStreamingMessageRequest stream)) {
			throw new UnsupportedOperationException(
					"Only " + SendStreamingMessageRequest.METHOD + " is streamed, not " + request.getMethod());
		}
		SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MILLIS);
		MessageSendParams params = stream.getParams();
		// The run leaves the request thread: ran inline, it pinned a container worker for
		// the whole run and no byte went out until it finished, so the emitter's timeout
		// could never fire.
		this.executor.submit(() -> {
			try {
				RunResult result = run(params);
				TraceRecord trace = result.trace();
				if (trace == null) {
					emitter.send(new SendStreamingMessageResponse(stream.getId(), noTraceError(result)));
				}
				else {
					Task task = task(trace.runId(), result.success(), output(result, trace), result.error());
					emitter.send(new SendStreamingMessageResponse(stream.getId(), task));
					for (Artifact artifact : task.getArtifacts()) {
						emitter.send(new SendStreamingMessageResponse(stream.getId(), new TaskArtifactUpdateEvent(
								task.getId(), artifact, task.getContextId(), null, null, null)));
					}
					emitter
						.send(new SendStreamingMessageResponse(stream.getId(), new TaskStatusUpdateEvent(task.getId(),
								task.getStatus(), task.getContextId(), true, null)));
				}
				emitter.complete();
			}
			catch (Exception ex) {
				// The client ends its stream on the error; a stream the client has
				// already abandoned ends however it can. The wire carries the stable
				// message; the failure's detail rides the log, not the client.
				log.error("the a2a run failed", ex);
				try {
					emitter.send(new SendStreamingMessageResponse(stream.getId(),
							new JSONRPCError(500, "Internal server error", null)));
					emitter.complete();
				}
				catch (Exception sendFailure) {
					emitter.completeWithError(ex);
				}
			}
		});
		return emitter;
	}

	private JSONRPCResponse<?> messageSend(SendMessageRequest request) {
		RunResult result = run(request.getParams());
		TraceRecord trace = result.trace();
		if (trace == null) {
			return new JSONRPCErrorResponse(request.getId(), new InternalError(noTraceError(result).getMessage()));
		}
		return new SendMessageResponse(request.getId(),
				task(trace.runId(), result.success(), output(result, trace), result.error()));
	}

	private JSONRPCResponse<?> tasksGet(GetTaskRequest request) {
		TaskQueryParams params = request.getParams();
		Optional<TraceRecord> record = this.traceStore.findRun(params.id());
		if (record.isEmpty()) {
			return new GetTaskResponse(request.getId(), taskNotFound(params.id()));
		}
		TraceRecord run = record.get();
		return new GetTaskResponse(request.getId(), task(run.runId(), run.success(), run.outputExcerpt(), run.error()));
	}

	private JSONRPCResponse<?> tasksCancel(CancelTaskRequest request) {
		TaskIdParams params = request.getParams();
		Optional<TraceRecord> record = this.traceStore.findRun(params.id());
		if (record.isEmpty()) {
			return new CancelTaskResponse(request.getId(), taskNotFound(params.id()));
		}
		TraceRecord run = record.get();
		String refusal = "Task " + params.id() + " is already " + (run.success() ? "COMPLETED" : "FAILED")
				+ " and was not cancelled: the run is synchronous, so by the time it is recorded it has already"
				+ " returned and there is no plan left to stop.";
		TaskStatus status = new TaskStatus(run.success() ? TaskState.COMPLETED : TaskState.FAILED,
				agentMessage(params.id(), refusal), null);
		return new CancelTaskResponse(request.getId(), new Task(run.runId(), run.runId(), status,
				artifacts(run.runId(), run.success(), run.outputExcerpt()), List.of(), null));
	}

	private RunResult run(MessageSendParams params) {
		return this.runService.run(this.sourceUri, metadataValue(params.metadata(), GOAL_KEY),
				inputText(params.message()), metadataValue(params.metadata(), PLANNER_KEY), this.tier);
	}

	private Task task(String runId, boolean success, String output, String error) {
		TaskStatus status = (success) ? new TaskStatus(TaskState.COMPLETED, null, null)
				: new TaskStatus(TaskState.FAILED, agentMessage(runId, error), null);
		return new Task(runId, runId, status, artifacts(runId, success, output), List.of(), null);
	}

	private List<Artifact> artifacts(String runId, boolean success, String output) {
		if (!success || output == null || output.isBlank()) {
			return List.of();
		}
		return List.of(new Artifact(runId + "-" + ARTIFACT_NAME, ARTIFACT_NAME, null, List.of(new TextPart(output)),
				null, null));
	}

	private Message agentMessage(String taskId, String text) {
		return new Message(Message.Role.AGENT, List.of(new TextPart((text != null) ? text : "")), taskId, taskId,
				taskId, null, null, null);
	}

	private static String inputText(Message message) {
		List<String> texts = new ArrayList<>();
		for (var part : message.getParts()) {
			if (part instanceof TextPart text) {
				texts.add(text.getText());
			}
		}
		return String.join("\n", texts);
	}

	private static String metadataValue(Map<String, Object> metadata, String key) {
		Object value = (metadata != null) ? metadata.get(key) : null;
		return (value != null) ? value.toString() : null;
	}

	private static String output(RunResult result, TraceRecord trace) {
		return (result.output() != null) ? result.output() : trace.outputExcerpt();
	}

	private static InternalError noTraceError(RunResult result) {
		return new InternalError("The run finished but wrote no trace record, so it has no task id"
				+ ((result.error() != null) ? "; run error was: " + result.error() : ""));
	}

	private static TaskNotFoundError taskNotFound(String taskId) {
		return new TaskNotFoundError(null, "No run recorded with task id " + taskId, null);
	}

}
