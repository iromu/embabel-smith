/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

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

// A per-process listener that turns a running run into the progress lines the shell renders
// live: each notable event appends one line and the lines so far go to the sink, which the
// host wraps into the STATE_SNAPSHOT event the AG-UI client applies to agent.state. That is
// what makes a run read as progressive instead of one answer at the end.
final class RunProgressEvents implements AgenticEventListener {

	private final List<String> lines = new CopyOnWriteArrayList<>();

	private final Consumer<List<String>> sink;

	RunProgressEvents(Consumer<List<String>> sink) {
		this.sink = sink;
	}

	@Override
	public void onProcessEvent(AgentProcessEvent event) {
		var line = lineOf(event);
		if (line != null) {
			this.lines.add(line);
			this.sink.accept(List.copyOf(this.lines));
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

	private static String nameOf(Action action) {
		return action.shortName();
	}

	private static String seconds(Duration duration) {
		return String.format(Locale.ROOT, "%.1fs", duration.toMillis() / 1000.0);
	}

}
