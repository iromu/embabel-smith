/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import com.embabel.agent.api.event.ActionExecutionResultEvent;
import com.embabel.agent.api.event.ActionExecutionStartEvent;
import com.embabel.agent.api.event.AgentProcessEvent;
import com.embabel.agent.api.event.ProgressUpdateEvent;
import com.embabel.agent.core.Action;
import com.embabel.agent.core.ActionStatus;
import com.embabel.agent.core.ActionStatusCode;
import com.embabel.agent.core.AgentProcess;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// The lines the shell renders live: one per notable event, in arrival order, and nothing
// for the bookkeeping the run's own result already reports.
class RunProgressEventsTest {

	private final AgentProcess process = mock(AgentProcess.class);

	@Nested
	class anActionRunning {

		@Test
		void oneSnapshotPerNotableEventCarryingEveryLineSoFar() {
			var snapshots = new ArrayList<List<String>>();
			var listener = new RunProgressEvents(snapshots::add);
			var action = actionNamed("writeBrief");
			listener.onProcessEvent(new ActionExecutionStartEvent(process, action));
			listener.onProcessEvent(new ActionExecutionResultEvent(process, action,
					new ActionStatus(Duration.ofSeconds(3), ActionStatusCode.SUCCEEDED), Duration.ofSeconds(3)));
			listener.onProcessEvent(new ProgressUpdateEvent(process, "scanning", 2, 5));
			assertThat(snapshots).hasSize(3);
			assertThat(snapshots.get(2)).containsExactly("▸ writeBrief", "✓ writeBrief — 3.0s", "scanning 2/5");
		}

	}

	@Nested
	class anActionFailing {

		@Test
		void readsAsAFailedLine() {
			var snapshots = new ArrayList<List<String>>();
			var listener = new RunProgressEvents(snapshots::add);
			var action = actionNamed("writeBrief");
			listener.onProcessEvent(new ActionExecutionResultEvent(process, action,
					new ActionStatus(Duration.ofSeconds(1), ActionStatusCode.FAILED), Duration.ofMillis(1200)));
			assertThat(snapshots.get(0)).containsExactly("✗ writeBrief — 1.2s");
		}

	}

	@Nested
	class anEventTheShellDoesNotShow {

		@Test
		void neverReachesTheSink() {
			var snapshots = new ArrayList<List<String>>();
			var listener = new RunProgressEvents(snapshots::add);
			listener.onProcessEvent(mock(AgentProcessEvent.class));
			assertThat(snapshots).isEmpty();
		}

	}

	private static Action actionNamed(String name) {
		var action = mock(Action.class);
		when(action.shortName()).thenReturn(name);
		return action;
	}

}
