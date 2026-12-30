/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.copilotkit;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.iromu.embabel.smith.a2uirender.A2uiEmitter;
import org.iromu.embabel.smith.a2uirender.LayoutDocuments;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.runtime.streaming.TokenDeltaRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

// The endpoint surface the @copilotkit/vue client speaks: it identifies the runtime through
// /api/copilotkit/info — the handshake its provider makes before the first message — then
// POSTs a RunAgentInput to the agent's run route and reads back an SSE stream of AG-UI
// events. The runtime is self-hosted SSE mode: no Intelligence cloud, no server-side
// threads, no suggestions — the chat's whole need is the run stream. A run answers through
// the spec's presentation declaration: a spec that declares one answers with its widget —
// the operations ride an ACTIVITY_SNAPSHOT under the a2ui-surface activity type — and a
// spec that declares none answers with the engine's text reply.
@RestController
public class CopilotKitController {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static final Logger log = LoggerFactory.getLogger(CopilotKitController.class);

	// Matches the installed @copilotkit packages; the client compares it against itself.
	private static final String VERSION = "1.93.0";

	/**
	 * A GOAP run makes model calls and can take tens of seconds; the stream outlives
	 * that.
	 */
	private static final long STREAM_TIMEOUT_MILLIS = 10 * 60 * 1000L;

	private final A2uiEmitter emitter = new A2uiEmitter();

	private final AgentSpecRunService runService;

	private final String sourceUri;

	private final TrustTier tier;

	private final String layoutSpec;

	private final LayoutDocuments layouts;

	// Null when the boot has the reply-streaming switch off: the run then has no deltas
	// to hear, and the snapshots simply carry an empty draft.
	private final TokenDeltaRegistry tokenDeltas;

	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	public CopilotKitController(AgentSpecRunService runService, EmbabelSmithProperties settings,
			ObjectProvider<TokenDeltaRegistry> tokenDeltas) {
		this.runService = runService;
		this.sourceUri = settings.sourceOr("");
		this.tier = TrustTier.valueOf(settings.trustTierOr("HIGH").toUpperCase(Locale.ROOT));
		this.layoutSpec = settings.layoutOr("chat");
		this.layouts = new LayoutDocuments(this.layoutSpec);
		this.tokenDeltas = tokenDeltas.getIfAvailable();
	}

	@GetMapping("/api/copilotkit/info")
	public Map<String, Object> info() {
		return Map.of("version", VERSION, "mode", "sse", "agents",
				Map.of("default",
						Map.of("name", "runtime-copilotkit", "description",
								"The CopilotKit surface's in-process runtime")),
				// Every thread endpoint off: the self-hosted runtime keeps no server-side
				// threads, so the client neither lists nor connects them.
				"threadEndpoints",
				Map.of("list", false, "inspect", false, "mutations", false, "realtimeMetadata", false), "suggestions",
				false);
	}

	// The shell the chat renders: the runtime's layout property names the built-in chat
	// or points at a document, and this serves that document. The greeting is this
	// surface's own endpoint, so it does not ride here.
	@GetMapping("/api/layout")
	public Map<String, Object> layout() {
		return Map.of("layout", this.layoutSpec, "surface", MAPPER.convertValue(this.layouts.document(), Object.class));
	}

	@PostMapping(value = "/api/copilotkit/agent/{agentId}/run", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public SseEmitter run(@RequestBody Map<String, Object> input) {
		var sse = new SseEmitter(STREAM_TIMEOUT_MILLIS);
		var threadId = text(input.get("threadId"));
		var runId = text(input.get("runId"));
		this.executor.submit(() -> {
			// The listener owns the run's reply draft from its first event on: the
			// model's tokens reach it through the registry, and each one rides the
			// next snapshot out as draft text the chat types.
			var progress = new RunProgressEvents(this.tokenDeltas,
					(lines, draft) -> send(sse, stateSnapshot(lines, draft)));
			try {
				send(sse, runStarted(threadId, runId));
				var goal = goalFrom(input);
				var userText = lastUserText(input);
				var result = this.runService.run(this.sourceUri, goal, userText, null, this.tier, null, progress);
				if (result.presentation() != null) {
					// The structured tree rides the result when the goal produced one; a
					// text answer re-enters the surface as the text node it is.
					var goalOutput = (result.outputJson() != null) ? result.outputJson()
							: MAPPER.valueToTree(result.output());
					var operations = this.emitter.emit(result.trace(), result.presentation(), goalOutput);
					send(sse, activitySnapshot(runId, operations));
				}
				else {
					// The chat renders the reply as one assistant message: the AG-UI
					// text-message triple the client assembles into a bubble.
					send(sse, textMessageStart(runId));
					send(sse, textMessageContent(runId, replyText(result)));
					send(sse, textMessageEnd(runId));
				}
				send(sse, runFinished(threadId, runId));
				sse.complete();
			}
			catch (Exception ex) {
				// The client ends its run on RUN_ERROR; a stream the client has already
				// abandoned ends however it can.
				try {
					send(sse, runError(ex));
					sse.complete();
				}
				catch (RuntimeException sendFailure) {
					sse.completeWithError(ex);
				}
			}
			finally {
				progress.detach();
			}
		});
		return sse;
	}

	private static void send(SseEmitter sse, ObjectNode event) {
		try {
			sse.send(SseEmitter.event().data(MAPPER.writeValueAsString(event)));
		}
		catch (IOException | IllegalStateException ex) {
			throw new IllegalStateException("the AG-UI event could not be sent", ex);
		}
	}

	private static ObjectNode runStarted(String threadId, String runId) {
		var event = MAPPER.createObjectNode();
		event.put("type", "RUN_STARTED");
		event.put("threadId", threadId);
		event.put("runId", runId);
		return event;
	}

	private static ObjectNode runFinished(String threadId, String runId) {
		var event = MAPPER.createObjectNode();
		event.put("type", "RUN_FINISHED");
		event.put("threadId", threadId);
		event.put("runId", runId);
		return event;
	}

	// The wire carries the stable message; the failure's detail rides the log, not the
	// unauthenticated client.
	static ObjectNode runError(Exception ex) {
		log.error("the run failed", ex);
		var event = MAPPER.createObjectNode();
		event.put("type", "RUN_ERROR");
		event.put("message", "the run failed");
		return event;
	}

	// The live progress: one STATE_SNAPSHOT per notable event and per model delta,
	// carrying the run's lines so far and the reply the model is producing. The client
	// applies each snapshot to agent.state, so a chat that surfaces the state renders the
	// run as it unfolds instead of waiting for its one answer.
	static ObjectNode stateSnapshot(List<String> lines, String draft) {
		var event = MAPPER.createObjectNode();
		event.put("type", "STATE_SNAPSHOT");
		var snapshot = MAPPER.createObjectNode();
		var array = snapshot.putArray("progress");
		lines.forEach(array::add);
		snapshot.put("draft", draft);
		event.set("snapshot", snapshot);
		return event;
	}

	// The run's surface: the emitter's operation array under a2ui_operations, carried as
	// the content of an a2ui-surface activity. The client processes the operations into
	// the surface and dispatches the surface's actions back as a new run.
	private static ObjectNode activitySnapshot(String runId, ArrayNode operations) {
		var event = MAPPER.createObjectNode();
		event.put("type", "ACTIVITY_SNAPSHOT");
		event.put("messageId", runId + "-a2ui");
		event.put("activityType", "a2ui-surface");
		var content = MAPPER.createObjectNode();
		content.set("a2ui_operations", operations);
		event.set("content", content);
		return event;
	}

	private static String replyText(AgentSpecRunService.RunResult result) {
		var text = result.success() ? result.output() : result.error();
		return (text != null) ? text : "";
	}

	// The AG-UI text-message triple: the client assembles the three events into one
	// assistant message, the way a chat renders a plain answer.
	private static ObjectNode textMessageStart(String runId) {
		var event = MAPPER.createObjectNode();
		event.put("type", "TEXT_MESSAGE_START");
		event.put("messageId", runId + "-text");
		event.put("role", "assistant");
		return event;
	}

	private static ObjectNode textMessageContent(String runId, String delta) {
		var event = MAPPER.createObjectNode();
		event.put("type", "TEXT_MESSAGE_CONTENT");
		event.put("messageId", runId + "-text");
		event.put("delta", delta);
		return event;
	}

	private static ObjectNode textMessageEnd(String runId) {
		var event = MAPPER.createObjectNode();
		event.put("type", "TEXT_MESSAGE_END");
		event.put("messageId", runId + "-text");
		return event;
	}

	// The goal a run should execute travels in forwardedProps, mirroring the metadata the
	// A2A surface uses; the chat no longer picks one, so the key is absent and the engine
	// ranks.
	static String goalFrom(Map<String, Object> input) {
		var forwarded = input.get("forwardedProps");
		if (forwarded instanceof Map<?, ?> props) {
			var goal = props.get("goal");
			return (goal != null) ? goal.toString() : null;
		}
		return null;
	}

	static String lastUserText(Map<String, Object> input) {
		var messages = input.get("messages");
		if (messages instanceof List<?> list) {
			for (var i = list.size() - 1; i >= 0; i--) {
				if (list.get(i) instanceof Map<?, ?> message && "user".equals(message.get("role"))) {
					var content = message.get("content");
					return (content != null) ? content.toString() : null;
				}
			}
		}
		return null;
	}

	private static String text(Object value) {
		return (value != null) ? value.toString() : "";
	}

}
