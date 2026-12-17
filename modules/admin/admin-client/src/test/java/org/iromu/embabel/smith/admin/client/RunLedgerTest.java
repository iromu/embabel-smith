package org.iromu.embabel.smith.admin.client;

import java.time.Instant;

import com.embabel.agent.api.event.AgentProcessCompletedEvent;
import com.embabel.agent.api.event.AgentProcessCreationEvent;
import com.embabel.agent.api.event.AgentProcessFailedEvent;
import com.embabel.agent.api.event.AgentProcessTerminatedEvent;
import com.embabel.agent.api.event.StateTransitionEvent;
import com.embabel.agent.core.AgentProcess;
import com.embabel.plan.Goal;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RunLedgerTest {

	@Nested
	class WithARun {

		@Test
		void aCreationEventListsTheRunAsRunningWithItsGoal() {
			var ledger = new RunLedger();
			ledger.onProcessEvent(new AgentProcessCreationEvent(process("p-1", "the-goal")));

			assertThat(ledger.entries()).hasSize(1);
			var entry = ledger.entries().get(0);
			assertThat(entry.runId()).isEqualTo("p-1");
			assertThat(entry.goal()).isEqualTo("the-goal");
			assertThat(entry.status()).isEqualTo(RunStatus.RUNNING);
			assertThat(entry.startedAt()).isNotNull();
		}

		@Test
		void aRunWhoseProcessCarriesNoGoalListsANullGoal() {
			var ledger = new RunLedger();
			ledger.onProcessEvent(new AgentProcessCreationEvent(process("p-1", null)));

			assertThat(ledger.entries().get(0).goal()).isNull();
		}

		@Test
		void aCompletionEventMarksTheEntryCompletedAndKeepsItsStart() {
			var ledger = new RunLedger();
			ledger.onProcessEvent(new AgentProcessCreationEvent(process("p-1", "the-goal")));
			var startedAt = ledger.entries().get(0).startedAt();
			ledger.onProcessEvent(new AgentProcessCompletedEvent(process("p-1", "the-goal")));

			var entry = ledger.entries().get(0);
			assertThat(entry.status()).isEqualTo(RunStatus.COMPLETED);
			assertThat(entry.startedAt()).isEqualTo(startedAt);
		}

		@Test
		void aFailureEventMarksTheEntryFailed() {
			var ledger = new RunLedger();
			ledger.onProcessEvent(new AgentProcessCreationEvent(process("p-1", "the-goal")));
			ledger.onProcessEvent(new AgentProcessFailedEvent(process("p-1", "the-goal")));

			assertThat(ledger.entries().get(0).status()).isEqualTo(RunStatus.FAILED);
		}

		@Test
		void aTerminationEventMarksTheEntryTerminated() {
			var ledger = new RunLedger();
			ledger.onProcessEvent(new AgentProcessCreationEvent(process("p-1", "the-goal")));
			ledger.onProcessEvent(new AgentProcessTerminatedEvent(process("p-1", "the-goal")));

			assertThat(ledger.entries().get(0).status()).isEqualTo(RunStatus.TERMINATED);
		}

	}

	@Nested
	class WithEventsForARunTheLedgerNeverSaw {

		@Test
		void aFinishWithoutACreationIsIgnored() {
			var ledger = new RunLedger();
			ledger.onProcessEvent(new AgentProcessFailedEvent(process("p-unknown", "the-goal")));

			assertThat(ledger.entries()).isEmpty();
		}

	}

	@Nested
	class WithMoreRunsThanTheWindow {

		@Test
		void theOldestFinishedRunLeavesWhileInFlightRunsStay() {
			var ledger = new RunLedger(3);
			for (int i = 1; i <= 5; i++) {
				ledger.onProcessEvent(new AgentProcessCreationEvent(process("p-" + i, "the-goal")));
			}
			// Every entry is live state at this point: the window evicts nothing yet.
			assertThat(ledger.entries()).hasSize(5);

			ledger.onProcessEvent(new AgentProcessCompletedEvent(process("p-1", "the-goal")));

			assertThat(ledger.entries()).extracting(RunEntry::runId).containsExactly("p-2", "p-3", "p-4", "p-5");
		}

	}

	@Nested
	class WithAGoalThatArrivesAfterCreation {

		@Test
		void aLaterEventFillsTheGoalTheCreationEventCarriedAsNull() {
			var ledger = new RunLedger();
			ledger.onProcessEvent(new AgentProcessCreationEvent(process("p-1", null)));
			ledger.onProcessEvent(new StateTransitionEvent(process("p-1", "the-goal"), "planning", null));

			var entry = ledger.entries().get(0);
			assertThat(entry.goal()).isEqualTo("the-goal");
			assertThat(entry.status()).isEqualTo(RunStatus.RUNNING);
		}

	}

	@Nested
	class ClosedFromTheTraceStoresProof {

		@Test
		void markFailedClosesAnInFlightEntry() {
			var ledger = new RunLedger();
			ledger.onProcessEvent(new AgentProcessCreationEvent(process("p-1", "the-goal")));

			ledger.markFailed("p-1");

			assertThat(ledger.entries().get(0).status()).isEqualTo(RunStatus.FAILED);
		}

		@Test
		void markFailedForARunTheLedgerNeverSawIsIgnored() {
			var ledger = new RunLedger();

			ledger.markFailed("p-unknown");

			assertThat(ledger.entries()).isEmpty();
		}

	}

	@Nested
	class SeededFromTheTraceStore {

		@Test
		void aSeededRunListsAsTheTerminalStatusItCarries() {
			var ledger = new RunLedger();
			ledger.seedFinished("trace-run", "the-goal", RunStatus.COMPLETED, Instant.parse("2026-12-13T10:00:00Z"));

			var entry = ledger.entries().get(0);
			assertThat(entry.runId()).isEqualTo("trace-run");
			assertThat(entry.goal()).isEqualTo("the-goal");
			assertThat(entry.status()).isEqualTo(RunStatus.COMPLETED);
			assertThat(entry.refusalReason()).isNull();
		}

	}

	private static AgentProcess process(String id, String goalName) {
		AgentProcess process = mock(AgentProcess.class);
		when(process.getId()).thenReturn(id);
		if (goalName != null) {
			Goal goal = mock(Goal.class);
			when(goal.getName()).thenReturn(goalName);
			when(process.getGoal()).thenReturn(goal);
		}
		return process;
	}

}
