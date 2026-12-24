/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.time.Duration;
import java.util.Locale;

import com.embabel.agent.api.event.ActionExecutionResultEvent;
import com.embabel.agent.api.event.ActionExecutionStartEvent;
import com.embabel.agent.api.event.AgentProcessEvent;
import com.embabel.agent.api.event.AgentProcessPlanFormulatedEvent;
import com.embabel.agent.api.event.AgenticEventListener;
import com.embabel.agent.api.event.GoalAchievedEvent;
import com.embabel.agent.api.event.LlmRequestEvent;
import com.embabel.agent.api.event.LlmResponseEvent;
import com.embabel.agent.api.event.LlmRetryEvent;
import com.embabel.agent.api.event.ProgressUpdateEvent;
import com.embabel.agent.api.event.ReplanRequestedEvent;
import com.embabel.agent.api.event.ToolCallRequestEvent;
import com.embabel.agent.core.Action;
import com.embabel.agent.core.ActionStatusCode;
import org.iromu.embabel.smith.builder.BuildObserver;

// The eval runs' own execution turned into the build's observability: a running spec's
// notable events — the step it starts, the tool it calls, the model call it waits on, the
// goal it achieves — become one observer line each, so the stream shows which agent, goal,
// step or tool is being executed while the build evaluates the draft. The run's tokens
// travel beside the lines on the build's own thread scope; this listener only names what
// they belong to.
public final class BuildRunEvents implements AgenticEventListener {

	private final BuildObserver observer;

	public BuildRunEvents(BuildObserver observer) {
		this.observer = observer;
	}

	@Override
	public void onProcessEvent(AgentProcessEvent event) {
		String line = lineOf(event);
		if (line != null) {
			this.observer.event("run", line);
		}
	}

	// One line per event worth watching; null carries the bookkeeping the run's own
	// result
	// already reports.
	static String lineOf(AgentProcessEvent event) {
		if (event instanceof ActionExecutionStartEvent start) {
			return "▸ step " + nameOf(start.getAction());
		}
		if (event instanceof ActionExecutionResultEvent result) {
			return markOf(result.getActionStatus().getStatus()) + " step " + nameOf(result.getAction()) + " — "
					+ seconds(result.getRunningTime());
		}
		if (event instanceof GoalAchievedEvent goal) {
			return "✓ goal '" + goal.getGoal().getName() + "' achieved";
		}
		if (event instanceof LlmRequestEvent<?> request) {
			return "· model call — " + nameOf(request.getAction());
		}
		if (event instanceof LlmResponseEvent<?> response) {
			return "· model answered — " + seconds(response.getRunningTime());
		}
		if (event instanceof ToolCallRequestEvent tool) {
			return "· tool " + tool.getTool();
		}
		if (event instanceof LlmRetryEvent retry) {
			return "· model retry — attempt " + retry.getAttempts() + " of " + retry.getMaxAttempts();
		}
		if (event instanceof ProgressUpdateEvent progress) {
			return progress.getName() + " " + progress.getCurrent() + "/" + progress.getTotal();
		}
		if (event instanceof AgentProcessPlanFormulatedEvent) {
			return "plan formulated";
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
	// survive
	// that, because a listener exception kills the rest of this event's handling.
	private static String nameOf(Action action) {
		return (action != null) ? action.shortName() : "llm";
	}

	private static String seconds(Duration duration) {
		return String.format(Locale.ROOT, "%.1fs", duration.toMillis() / 1000.0);
	}

}
