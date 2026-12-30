/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.copilotkit;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;

import com.embabel.agent.api.event.ActionExecutionResultEvent;
import com.embabel.agent.api.event.ActionExecutionStartEvent;
import com.embabel.agent.api.event.AgentProcessEvent;
import com.embabel.agent.api.event.AgentProcessPlanFormulatedEvent;
import com.embabel.agent.api.event.AgenticEventListener;
import com.embabel.agent.api.event.LlmRequestEvent;
import com.embabel.agent.api.event.LlmResponseEvent;
import com.embabel.agent.api.event.LlmRetryEvent;
import com.embabel.agent.api.event.ProgressUpdateEvent;
import com.embabel.agent.api.event.ReplanRequestedEvent;
import com.embabel.agent.api.event.ToolCallRequestEvent;
import com.embabel.agent.core.Action;
import com.embabel.agent.core.ActionStatusCode;
import org.iromu.embabel.smith.runtime.streaming.TokenDeltaRegistry;

// A per-process listener that turns a running run into the progress lines the surface
// renders live: each notable event appends one line, and the lines so far — with the reply
// the model is producing, once the run's model calls stream it — go to the sink, which the
// host wraps into the AG-UI STATE_SNAPSHOT events the run route streams. That is what makes
// a run read as progressive instead of one answer at the end.
//
// The reply draft arrives from the model's own stream thread, on a different clock from the
// run's events, but the two travel to the client in one snapshot — so every mutation takes
// the lock and the push stays inside it.
final class RunProgressEvents implements AgenticEventListener {

	private final List<String> lines = new ArrayList<>();

	// The model's tokens exactly as they arrive — the draft the surface types is this
	// text projected (see projectReply), so the raw text is kept beside it.
	private final StringBuilder raw = new StringBuilder();

	private String draft = "";

	private final Object lock = new Object();

	private final BiConsumer<List<String>, String> sink;

	// Null when the boot has no reply-streaming switch on: the run then has no deltas to
	// hear, and the snapshot simply carries an empty draft.
	private final TokenDeltaRegistry registry;

	private String processId;

	RunProgressEvents(TokenDeltaRegistry registry, BiConsumer<List<String>, String> sink) {
		this.registry = registry;
		this.sink = sink;
	}

	@Override
	public void onProcessEvent(AgentProcessEvent event) {
		synchronized (this.lock) {
			// The run's first event names its process; from here the platform keys the
			// process's model tokens to it, and the sink hears them as they stream.
			if ((this.registry != null) && (this.processId == null)) {
				this.processId = event.getProcessId();
				this.registry.register(this.processId, this::publishDelta);
			}
			var changed = false;
			if (event instanceof LlmRequestEvent<?>) {
				// A new model call starts a new reply: the raw text and the draft it
				// projects both clear, so the surface types the call that is generating
				// rather than every call so far.
				if (this.raw.length() > 0) {
					this.raw.setLength(0);
					this.draft = "";
					changed = true;
				}
			}
			var line = lineOf(event);
			if (line != null) {
				this.lines.add(line);
				changed = true;
			}
			if (changed) {
				push();
			}
		}
	}

	private void publishDelta(String delta) {
		synchronized (this.lock) {
			this.raw.append(delta);
			this.draft = projectReply(this.raw.toString());
			push();
		}
	}

	private void push() {
		this.sink.accept(List.copyOf(this.lines), this.draft);
	}

	// A structured reply arrives as JSON whose reply field carries the text; the draft
	// shows the text, not the envelope — ChatGPT-style typing for the goals that answer
	// through a message type. The field is the envelope's content field or, for the
	// message-type parts envelope the schema-bound models answer with, the text part's
	// text field. A reply that is not an envelope — plain text — is its own draft. The
	// projection runs over everything accumulated so far, so a marker split across two
	// deltas still reads.
	private static final Pattern REPLY_FIELD = Pattern.compile("\"(?:content|text)\"\\s*:\\s*\"");

	private static String projectReply(String raw) {
		if (!raw.startsWith("{")) {
			return raw;
		}
		// The reply is the envelope's last content/text field: a reasoning or metadata
		// part serialized before it carries one of those keys too, and the first match
		// would type that field's text instead.
		var matcher = REPLY_FIELD.matcher(raw);
		int start = -1;
		while (matcher.find()) {
			start = matcher.end();
		}
		if (start < 0) {
			// An envelope prefix still arriving — a brace and the start of the reply
			// field — is not the reply; the draft waits for the text.
			return "";
		}
		var text = new StringBuilder();
		var escaped = false;
		for (var i = start; i < raw.length(); i++) {
			var c = raw.charAt(i);
			if (escaped) {
				// An escape sequence reads as the character it stands for; mid-stream
				// the sequence may only have half arrived, and the draft forgives it.
				switch (c) {
					case 'n' -> text.append('\n');
					case 't' -> text.append('\t');
					case 'r' -> text.append('\r');
					default -> text.append(c);
				}
				escaped = false;
			}
			else if (c == '\\') {
				escaped = true;
			}
			else if (c == '"') {
				// The reply string ends; whatever follows is the envelope.
				break;
			}
			else {
				text.append(c);
			}
		}
		return text.toString();
	}

	// The run answered or failed: the process's tokens stop, whoever is still holding
	// them.
	void detach() {
		if (this.registry != null) {
			this.registry.unregister(this.processId);
		}
	}

	// One line per event worth watching; null carries everything the shell does not show
	// —
	// process bookkeeping the run's own result already reports.
	static String lineOf(AgentProcessEvent event) {
		if (event instanceof ActionExecutionStartEvent start) {
			return "▸ " + nameOf(start.getAction());
		}
		if (event instanceof ActionExecutionResultEvent result) {
			return markOf(result.getActionStatus().getStatus()) + " " + nameOf(result.getAction()) + " — "
					+ seconds(result.getRunningTime());
		}
		if (event instanceof LlmRequestEvent<?> request) {
			return "· model call " + nameOf(request.getAction());
		}
		if (event instanceof LlmResponseEvent<?> response) {
			return "· model answered — " + seconds(response.getRunningTime());
		}
		if (event instanceof ToolCallRequestEvent tool) {
			return "· tool " + tool.getTool();
		}
		if (event instanceof ProgressUpdateEvent progress) {
			return progress.getName() + " " + progress.getCurrent() + "/" + progress.getTotal();
		}
		if (event instanceof AgentProcessPlanFormulatedEvent) {
			return "plan formulated";
		}
		if (event instanceof LlmRetryEvent retry) {
			return "llm retry — attempt " + retry.getAttempts() + " of " + retry.getMaxAttempts();
		}
		if (event instanceof ReplanRequestedEvent) {
			return "re-plan requested";
		}
		return null;
	}

	private static String markOf(ActionStatusCode status) {
		if (status == ActionStatusCode.SUCCEEDED) {
			return "✓";
		}
		return (status == ActionStatusCode.FAILED) ? "✗" : "…";
	}

	// The prompt-runner path fires LlmRequestEvent without an action; the line must
	// survive that, because a listener exception kills the rest of this event's handling.
	private static String nameOf(Action action) {
		return (action != null) ? action.shortName() : "llm";
	}

	private static String seconds(Duration duration) {
		return String.format(Locale.ROOT, "%.1fs", duration.toMillis() / 1000.0);
	}

}
