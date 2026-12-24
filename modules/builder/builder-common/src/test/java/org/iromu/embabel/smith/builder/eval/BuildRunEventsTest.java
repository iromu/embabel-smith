/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import com.embabel.agent.api.event.ActionExecutionResultEvent;
import com.embabel.agent.api.event.ActionExecutionStartEvent;
import com.embabel.agent.api.event.AgentProcessEvent;
import com.embabel.agent.api.event.GoalAchievedEvent;
import com.embabel.agent.api.event.ProgressUpdateEvent;
import com.embabel.agent.core.Action;
import com.embabel.agent.core.ActionStatus;
import com.embabel.agent.core.ActionStatusCode;
import com.embabel.agent.core.AgentProcess;
import com.embabel.plan.Goal;
import com.embabel.plan.WorldState;
import org.iromu.embabel.smith.builder.BuildObserver;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// The eval runs' execution as the build's observability reads it: one line per notable
// event — the step started, the step's verdict, the progress, the achieved goal — and
// nothing for the bookkeeping the run's own result already reports.
class BuildRunEventsTest {

	private final AgentProcess process = mock(AgentProcess.class);

	@Test
	void everyNotableEventBecomesOneBuildLine() {
		var lines = new ArrayList<String>();
		var listener = new BuildRunEvents(recordingInto(lines));
		var action = actionNamed("surveyBlueprint");

		listener.onProcessEvent(new ActionExecutionStartEvent(process, action));
		listener.onProcessEvent(new ActionExecutionResultEvent(process, action,
				new ActionStatus(Duration.ofSeconds(2), ActionStatusCode.SUCCEEDED), Duration.ofSeconds(2)));
		listener.onProcessEvent(new ProgressUpdateEvent(process, "scanning", 2, 5));
		listener.onProcessEvent(new GoalAchievedEvent(process, mock(WorldState.class), goalNamed("survey_goal")));

		assertThat(lines).containsExactly("run: ▸ step surveyBlueprint", "run: ✓ step surveyBlueprint — 2.0s",
				"run: scanning 2/5", "run: ✓ goal 'survey_goal' achieved");
	}

	@Test
	void aFailedStepReadsAsACross() {
		var lines = new ArrayList<String>();
		var listener = new BuildRunEvents(recordingInto(lines));
		listener.onProcessEvent(new ActionExecutionResultEvent(process, actionNamed("draftSpec"),
				new ActionStatus(Duration.ofMillis(900), ActionStatusCode.FAILED), Duration.ofMillis(900)));
		assertThat(lines).containsExactly("run: ✗ step draftSpec — 0.9s");
	}

	@Test
	void bookkeepingEventsCarryNoLine() {
		var lines = new ArrayList<String>();
		var listener = new BuildRunEvents(recordingInto(lines));
		listener.onProcessEvent(mock(AgentProcessEvent.class));
		assertThat(lines).isEmpty();
	}

	private static BuildObserver recordingInto(List<String> lines) {
		return new BuildObserver() {
			@Override
			public void stage(String stage, StageState state, long elapsedMillis) {
			}

			@Override
			public void event(String kind, String message) {
				lines.add(kind + ": " + message);
			}
		};
	}

	private static Action actionNamed(String name) {
		var action = mock(Action.class);
		when(action.shortName()).thenReturn(name);
		return action;
	}

	private static Goal goalNamed(String name) {
		var goal = mock(Goal.class);
		when(goal.getName()).thenReturn(name);
		return goal;
	}

}
