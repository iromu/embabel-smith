/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.core.TrustTier;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

// The runtime surface a CopilotKit client speaks: it discovers the module's one agent through
// /api/agui/info, then POSTs a RunAgentInput to the agent's run route and reads back an SSE
// stream of AG-UI events. While the run is in flight the stream also carries STATE_SNAPSHOT
// events with the run's progress lines, so the client renders the run as it unfolds. A run
// answers through the pack's presentation declaration: a pack
// that declares one answers with its widget — the A2UI rides in an ACTIVITY_SNAPSHOT event
// under the a2ui-surface activity type the Vue renderer keys off, and the operation array is
// exactly what A2uiEmitter already produces; a pack that declares none answers with a text
// reply, the runtime's own rendering inside the shell.
@RestController
public class AguiController {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private final A2uiEmitter emitter = new A2uiEmitter();

	private final AgentSpecRunService runService;

	private final String sourceUri;

	private final TrustTier tier;

	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	public AguiController(AgentSpecRunService runService, EmbabelSmithProperties settings) {
		this.runService = runService;
		this.sourceUri = settings.sourceOr("");
		this.tier = TrustTier.valueOf(settings.trustTierOr("HIGH").toUpperCase(Locale.ROOT));
	}

	// The client's discovery handshake: it registers one run agent per entry of the
	// agents
	// map, and the page's default agent is the one it resolves.
	@GetMapping("/api/agui/info")
	public Map<String, Object> info() {
		return Map.of("agents", Map.of("default",
				Map.of("name", "runtime-a2ui", "description", "The A2UI surface's in-process runtime")));
	}

	@PostMapping(value = "/api/agui/agent/{agentId}/run", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public SseEmitter agui(@RequestBody Map<String, Object> input) {
		var sse = new SseEmitter(0L);
		var threadId = text(input.get("threadId"));
		var runId = text(input.get("runId"));
		this.executor.submit(() -> {
			try {
				send(sse, runStarted(threadId, runId));
				var goal = goalFrom(input);
				var action = actionFrom(input);
				var userText = (action != null) ? inputFromAction(action) : lastUserText(input);
				var progress = new RunProgressEvents((lines) -> send(sse, stateSnapshot(lines)));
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

	private static ObjectNode runError(Exception ex) {
		var event = MAPPER.createObjectNode();
		event.put("type", "RUN_ERROR");
		event.put("message", (ex.getMessage() != null) ? ex.getMessage() : ex.getClass().getSimpleName());
		return event;
	}

	// The live progress: one STATE_SNAPSHOT per notable event, carrying the run's lines
	// so
	// far. The client applies each snapshot to agent.state, so the shell renders the run
	// as
	// it unfolds instead of waiting for its one answer.
	private static ObjectNode stateSnapshot(List<String> lines) {
		var event = MAPPER.createObjectNode();
		event.put("type", "STATE_SNAPSHOT");
		var snapshot = MAPPER.createObjectNode();
		var array = snapshot.putArray("progress");
		lines.forEach(array::add);
		event.set("snapshot", snapshot);
		return event;
	}

	// The run's surface: the emitter's operation array under a2ui_operations, carried as
	// the
	// content of an a2ui-surface activity. The Vue renderer processes the operations into
	// the
	// surface and dispatches the surface's actions back as a new run.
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
	// A2A surface uses.
	private static String goalFrom(Map<String, Object> input) {
		var forwarded = input.get("forwardedProps");
		if (forwarded instanceof Map<?, ?> props) {
			var goal = props.get("goal");
			return (goal != null) ? goal.toString() : null;
		}
		return null;
	}

	// A surface action re-runs the goal with the action under forwardedProps.a2uiAction,
	// so
	// an action is a new run's input, never a resume — the semantics /api/action gives.
	private static Object actionFrom(Map<String, Object> input) {
		var forwarded = input.get("forwardedProps");
		if (forwarded instanceof Map<?, ?> props) {
			return props.get("a2uiAction");
		}
		return null;
	}

	private static String inputFromAction(Object action) {
		if (!(action instanceof Map<?, ?> actionMap)) {
			return null;
		}
		var parts = new ArrayList<String>();
		var userMessage = actionMap.get("userMessage");
		if (userMessage != null && !userMessage.toString().isBlank()) {
			parts.add(userMessage.toString().trim());
		}
		if (actionMap.get("context") instanceof Map<?, ?> context) {
			var entries = new TreeMap<String, String>();
			for (var entry : context.entrySet()) {
				if (entry.getKey() != null) {
					entries.put(entry.getKey().toString(), String.valueOf(entry.getValue()));
				}
			}
			entries.forEach((key, value) -> parts.add(key + ": " + value));
		}
		return parts.isEmpty() ? null : String.join("\n", parts);
	}

	private static String lastUserText(Map<String, Object> input) {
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
