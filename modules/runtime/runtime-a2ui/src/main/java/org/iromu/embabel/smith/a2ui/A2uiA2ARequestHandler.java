/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import com.embabel.agent.a2a.server.A2ARequestHandler;
import io.a2a.spec.Artifact;
import io.a2a.spec.CancelTaskRequest;
import io.a2a.spec.CancelTaskResponse;
import io.a2a.spec.DataPart;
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
import io.a2a.spec.Part;
import io.a2a.spec.SendMessageRequest;
import io.a2a.spec.SendMessageResponse;
import io.a2a.spec.SendStreamingMessageRequest;
import io.a2a.spec.SendStreamingMessageResponse;
import io.a2a.spec.StreamingJSONRPCRequest;
import io.a2a.spec.Task;
import io.a2a.spec.TaskIdParams;
import io.a2a.spec.TaskNotFoundError;
import io.a2a.spec.TaskQueryParams;
import io.a2a.spec.TaskState;
import io.a2a.spec.TaskStatus;
import io.a2a.spec.TaskStatusUpdateEvent;
import io.a2a.spec.TextPart;
import org.iromu.embabel.smith.a2uirender.A2uiEmitter;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.AgentSpecRunService.RunResult;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.runtime.streaming.TokenDeltaRegistry;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.iromu.embabel.smith.trace.TraceStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.ObjectMapper;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

// The surface's A2A leg: every run crosses this handler as one A2A task, and the A2UI
// extension's wire shapes ride the task's DataParts — the emitter's operation array under
// the extension's MIME type. A message that offers no renderer capabilities for the
// version gets no A2UI payload, per the extension's scoping rule, and the run answers as
// plain text instead. A renderer's action arrives as an A2UI DataPart on the message and
// starts a new run, never a resume.
public class A2uiA2ARequestHandler implements A2ARequestHandler {

	/**
	 * The metadata key the renderer's catalog capabilities ride under (extension v1.0).
	 */
	public static final String RENDERER_CAPABILITIES_KEY = "a2uiRendererCapabilities";

	/** The metadata key the renderer's data-model sync rides under (extension v1.0). */
	public static final String RENDERER_DATA_MODEL_KEY = "a2uiRendererDataModel";

	/**
	 * The message metadata key naming the goal to run — the A2A surface's key, restated.
	 */
	public static final String GOAL_KEY = "goal";

	/** The message metadata key naming the planner to run it with. */
	public static final String PLANNER_KEY = "planner";

	/** The DataPart metadata value marking its payload as A2UI messages. */
	static final String A2UI_MIME_TYPE = "application/a2ui+json";

	// The 0.3 SDK types DataPart.data as an object, so the extension's message list
	// travels wrapped under this key; A2A 1.0's data carries the list bare.
	static final String A2UI_MESSAGES_KEY = "a2uiMessages";

	/** The extension protocol version this handler speaks. */
	static final String PROTOCOL_VERSION = "1.0";

	private static final String SURFACE_ARTIFACT_NAME = "a2ui-surface";

	private static final String TEXT_ARTIFACT_NAME = "output";

	/**
	 * A GOAP run makes model calls and can take tens of seconds; the stream outlives
	 * that.
	 */
	private static final long STREAM_TIMEOUT_MILLIS = 10 * 60 * 1000L;

	/** The one draft surface a stream types the reply into while the run is in flight. */
	private static final String DRAFT_SURFACE_ID = "smith-draft";

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static final Logger log = LoggerFactory.getLogger(A2uiA2ARequestHandler.class);

	private final A2uiEmitter emitter = new A2uiEmitter();

	private final AgentSpecRunService runService;

	private final TraceStore traceStore;

	private final String sourceUri;

	private final TrustTier tier;

	// Null when the boot has the reply-streaming switch off: streams then carry progress
	// only, with no draft to type.
	private final TokenDeltaRegistry tokenDeltas;

	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	public A2uiA2ARequestHandler(AgentSpecRunService runService, TraceStore traceStore, String sourceUri,
			TrustTier tier, TokenDeltaRegistry tokenDeltas) {
		this.runService = runService;
		this.traceStore = traceStore;
		this.sourceUri = sourceUri;
		this.tier = tier;
		this.tokenDeltas = tokenDeltas;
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

	// The stream carries the run as it happens: one progress Message event per notable
	// event and per model delta — the lines so far and the reply being typed — then the
	// task and its terminal status. The run itself reports no progress of its own beyond
	// these.
	@Override
	public SseEmitter handleJsonRpcStream(StreamingJSONRPCRequest<?> request) {
		if (!(request instanceof SendStreamingMessageRequest stream)) {
			throw new UnsupportedOperationException(
					"Only " + SendStreamingMessageRequest.METHOD + " is streamed, not " + request.getMethod());
		}
		SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MILLIS);
		MessageSendParams params = stream.getParams();
		boolean offersA2ui = offersA2ui(params.message());
		String goal = metadataValue(params.metadata(), GOAL_KEY);
		String planner = metadataValue(params.metadata(), PLANNER_KEY);
		String input = inputText(params.message(), actionFrom(params.message()));
		this.executor.submit(() -> {
			// The listener owns the run's reply draft from its first event on: the
			// model's
			// tokens reach it through the registry, and each one goes out as a progress
			// event the renderer types from.
			var draftStarted = new AtomicBoolean();
			var progress = new RunProgressEvents(this.tokenDeltas,
					(lines, draft) -> sendProgress(emitter, stream.getId(), lines, draft, draftStarted, offersA2ui));
			try {
				RunResult result = this.runService.run(this.sourceUri, goal, input, planner, this.tier, null, progress);
				TraceRecord trace = result.trace();
				if (trace == null) {
					emitter.send(new SendStreamingMessageResponse(stream.getId(), noTraceError(result)));
				}
				else {
					Task task = task(trace.runId(), result, offersA2ui);
					emitter.send(new SendStreamingMessageResponse(stream.getId(), task));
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
				log.error("the a2ui run failed", ex);
				try {
					emitter.send(new SendStreamingMessageResponse(stream.getId(),
							new JSONRPCError(500, "Internal server error", null)));
					emitter.complete();
				}
				catch (Exception sendFailure) {
					emitter.completeWithError(ex);
				}
			}
			finally {
				progress.detach();
			}
		});
		return emitter;
	}

	private JSONRPCResponse<?> messageSend(SendMessageRequest request) {
		MessageSendParams params = request.getParams();
		boolean offersA2ui = offersA2ui(params.message());
		RunResult result = this.runService.run(this.sourceUri, metadataValue(params.metadata(), GOAL_KEY),
				inputText(params.message(), actionFrom(params.message())),
				metadataValue(params.metadata(), PLANNER_KEY), this.tier);
		TraceRecord trace = result.trace();
		if (trace == null) {
			return new JSONRPCErrorResponse(request.getId(), new InternalError(noTraceError(result).getMessage()));
		}
		return new SendMessageResponse(request.getId(), task(trace.runId(), result, offersA2ui));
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
				task(run.runId(), run.success(), run.outputExcerpt(), run.error()).getArtifacts(), List.of(), null));
	}

	// The extension's scoping rule: a message carrying no renderer capabilities for this
	// version is a turn in which the renderer offers no A2UI, and the run answers as
	// text.
	private static boolean offersA2ui(Message message) {
		Map<String, Object> metadata = message.getMetadata();
		if (metadata == null) {
			return false;
		}
		Object renderer = metadata.get(RENDERER_CAPABILITIES_KEY);
		if (!(renderer instanceof Map<?, ?> versioned)) {
			return false;
		}
		return versioned.get(PROTOCOL_VERSION) != null;
	}

	// A renderer-to-agent A2UI DataPart carries the extension's action message; a message
	// carrying none is a plain turn.
	private static SurfaceAction actionFrom(Message message) {
		for (Part<?> part : message.getParts()) {
			if (!(part instanceof DataPart data) || !isA2ui(data)) {
				continue;
			}
			Object messages = data.getData().get(A2UI_MESSAGES_KEY);
			if (!(messages instanceof List<?> list)) {
				continue;
			}
			for (Object message2 : list) {
				if (message2 instanceof Map<?, ?> entry && entry.get("action") instanceof Map<?, ?> action) {
					Object name = action.get("name");
					Object context = action.get("context");
					return new SurfaceAction((name != null) ? name.toString() : null,
							(context instanceof Map<?, ?> map) ? castContext(map) : Map.of());
				}
			}
		}
		return null;
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> castContext(Map<?, ?> map) {
		return (Map<String, Object>) map;
	}

	private static boolean isA2ui(DataPart part) {
		Map<String, Object> metadata = part.getMetadata();
		return (metadata != null) && A2UI_MIME_TYPE.equals(metadata.get("mimeType"));
	}

	// The run's input: the message's text, then the action's context — a dispatched
	// action
	// is a new run's input, never a resume.
	private static String inputText(Message message, SurfaceAction action) {
		var parts = new ArrayList<String>();
		for (Part<?> part : message.getParts()) {
			if (part instanceof TextPart text && (text.getText() != null) && !text.getText().isBlank()) {
				parts.add(text.getText().trim());
			}
		}
		if (action != null) {
			var entries = new TreeMap<String, String>();
			action.context().forEach((key, value) -> {
				if (key != null) {
					entries.put(key, String.valueOf(value));
				}
			});
			entries.forEach((key, value) -> parts.add(key + ": " + value));
		}
		return parts.isEmpty() ? null : String.join("\n", parts);
	}

	private Task task(String runId, RunResult result, boolean offersA2ui) {
		boolean success = result.success();
		TaskStatus status = (success) ? new TaskStatus(TaskState.COMPLETED, null, null)
				: new TaskStatus(TaskState.FAILED, agentMessage(runId, result.error()), null);
		return new Task(runId, runId, status, artifacts(runId, result, offersA2ui), List.of(), null);
	}

	private Task task(String runId, boolean success, String output, String error) {
		TaskStatus status = (success) ? new TaskStatus(TaskState.COMPLETED, null, null)
				: new TaskStatus(TaskState.FAILED, agentMessage(runId, error), null);
		return new Task(runId, runId, status, recordArtifacts(runId, success, output), List.of(), null);
	}

	// The successful run's answer: the emitter's operation array as the extension's
	// DataPart when the renderer offers A2UI, plain text otherwise. A failed run carries
	// no
	// artifact — the error rides the task's status.
	private List<Artifact> artifacts(String runId, RunResult result, boolean offersA2ui) {
		if (!result.success()) {
			return List.of();
		}
		if (offersA2ui) {
			return List.of(new Artifact(runId + "-" + SURFACE_ARTIFACT_NAME, SURFACE_ARTIFACT_NAME, null,
					List.of(surfacePart(result)), null, null));
		}
		return recordArtifacts(runId, true, output(result));
	}

	private List<Artifact> recordArtifacts(String runId, boolean success, String output) {
		if (!success || (output == null) || output.isBlank()) {
			return List.of();
		}
		return List.of(new Artifact(runId + "-" + TEXT_ARTIFACT_NAME, TEXT_ARTIFACT_NAME, null,
				List.of(new TextPart(output)), null, null));
	}

	private DataPart surfacePart(RunResult result) {
		var goalOutput = (result.outputJson() != null) ? result.outputJson() : MAPPER.valueToTree(result.output());
		var operations = this.emitter.emit(result.trace(), result.presentation(), goalOutput);
		// The emitter's Jackson 2 nodes travel as plain maps: the facade serializes under
		// the platform's Jackson 3, which would read Jackson 2 nodes as foreign beans.
		@SuppressWarnings("unchecked")
		var messages = (List<Map<String, Object>>) (List<?>) MAPPER.convertValue(operations, List.class);
		return new DataPart(Map.of(A2UI_MESSAGES_KEY, messages), Map.of("mimeType", A2UI_MIME_TYPE));
	}

	// One progress event per sink push: the lines so far as text, and — once the model is
	// typing and the renderer takes A2UI — the draft as A2UI messages against the one
	// draft
	// surface, created on the first tick that carries text.
	private void sendProgress(SseEmitter emitter, Object requestId, List<String> lines, String draft,
			AtomicBoolean draftStarted, boolean offersA2ui) {
		var parts = new ArrayList<Part<?>>();
		if (!lines.isEmpty()) {
			parts.add(new TextPart(String.join("\n", lines)));
		}
		if (offersA2ui && !draft.isBlank()) {
			var messages = new ArrayList<Map<String, Object>>();
			if (draftStarted.compareAndSet(false, true)) {
				messages.add(Map.of("version", PROTOCOL_VERSION, "createSurface",
						Map.of("surfaceId", DRAFT_SURFACE_ID, "catalogId", A2uiEmitter.CATALOG_ID)));
			}
			messages.add(Map.of("version", PROTOCOL_VERSION, "updateComponents", Map.of("surfaceId", DRAFT_SURFACE_ID,
					"components", List.of(Map.of("id", "draftText", "component", "Text", "text", draft)))));
			parts.add(new DataPart(Map.of(A2UI_MESSAGES_KEY, messages), Map.of("mimeType", A2UI_MIME_TYPE)));
		}
		if (parts.isEmpty()) {
			return;
		}
		try {
			var message = new Message(Message.Role.AGENT, List.copyOf(parts), "smith-progress", null, null, null, null,
					null);
			emitter.send(new SendStreamingMessageResponse(requestId, message));
		}
		catch (IOException | IllegalStateException ex) {
			throw new IllegalStateException("the progress event could not be sent", ex);
		}
	}

	private Message agentMessage(String taskId, String text) {
		return new Message(Message.Role.AGENT, List.of(new TextPart((text != null) ? text : "")), taskId, taskId,
				taskId, null, null, null);
	}

	private static String metadataValue(Map<String, Object> metadata, String key) {
		Object value = (metadata != null) ? metadata.get(key) : null;
		return (value != null) ? value.toString() : null;
	}

	private static String output(RunResult result) {
		return (result.output() != null) ? result.output() : result.trace().outputExcerpt();
	}

	private static InternalError noTraceError(RunResult result) {
		return new InternalError("The run finished but wrote no trace record, so it has no task id"
				+ ((result.error() != null) ? "; run error was: " + result.error() : ""));
	}

	private static TaskNotFoundError taskNotFound(String taskId) {
		return new TaskNotFoundError(null, "No run recorded with task id " + taskId, null);
	}

	record SurfaceAction(String name, Map<String, Object> context) {
	}

}
