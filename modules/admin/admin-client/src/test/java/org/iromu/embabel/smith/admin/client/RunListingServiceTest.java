package org.iromu.embabel.smith.admin.client;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.embabel.agent.api.event.AgentProcessCreationEvent;
import com.embabel.agent.core.AgentProcess;
import com.embabel.plan.Goal;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.iromu.embabel.smith.trace.TraceStore;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RunListingServiceTest {

	@Nested
	class WithARefusedRunInTheTraceStore {

		@Test
		void theRefusalListsAsRefusedCarryingItsReason() {
			var store = new InMemoryTraceStore();
			store.append(record("trace-1", "cliDone", List.of(), false,
					"Run blocked by trust tier: agent specification 'shell' declares tool group(s) [shell] that require a higher trust tier (granted: standard)."));

			var service = new RunListingService(new RunLedger(), store);

			assertThat(service.listing()).hasSize(1);
			var entry = service.listing().get(0);
			assertThat(entry.runId()).isEqualTo("trace-1");
			assertThat(entry.goal()).isEqualTo("cliDone");
			assertThat(entry.status()).isEqualTo(RunStatus.REFUSED);
			assertThat(entry.refusalReason()).contains("Run blocked by trust tier");
		}

	}

	@Nested
	class WithFinishedRunsInTheTraceStore {

		@Test
		void theirHistorySeedsTheLedgerAtBoot() {
			var store = new InMemoryTraceStore();
			store.append(record("trace-1", "the-goal",
					List.of(new TraceRecord.StepRecord("compute", "completed", 10L, null)), true, null));

			var service = new RunListingService(new RunLedger(), store);

			assertThat(service.listing()).extracting(RunEntry::runId).containsExactly("trace-1");
			assertThat(service.listing().get(0).status()).isEqualTo(RunStatus.COMPLETED);
		}

		@Test
		void aRunThatFailedAfterStepsRanSeedsAsFailedNotRefused() {
			var store = new InMemoryTraceStore();
			store.append(record("trace-1", "the-goal",
					List.of(new TraceRecord.StepRecord("compute", "failed", 10L, null)), false, "boom"));

			var service = new RunListingService(new RunLedger(), store);

			assertThat(service.listing().get(0).status()).isEqualTo(RunStatus.FAILED);
			assertThat(service.listing().get(0).refusalReason()).isNull();
		}

		@Test
		void theStepsForARecordedRunComeFromTheTraceStore() {
			var store = new InMemoryTraceStore();
			store.append(
					record("trace-1", "the-goal", List.of(new TraceRecord.StepRecord("compute", "completed", 10L, null),
							new TraceRecord.StepRecord("report", "failed", 5L, null)), true, null));

			var service = new RunListingService(new RunLedger(), store);

			assertThat(service.stepsFor("trace-1")).extracting(TraceRecord.StepRecord::name)
				.containsExactly("compute", "report");
		}

		@Test
		void stepsForARunTheTraceNeverRecordedAreEmpty() {
			var service = new RunListingService(new RunLedger(), new InMemoryTraceStore());

			assertThat(service.stepsFor("unknown")).isEmpty();
		}

	}

	@Nested
	class WithoutATraceStore {

		@Test
		void theListingCarriesTheLedgerAlone() {
			var ledger = new RunLedger();
			ledger.onProcessEvent(new AgentProcessCreationEvent(process("p-1", "the-goal")));

			var service = new RunListingService(ledger, null);

			assertThat(service.listing()).extracting(RunEntry::runId).containsExactly("p-1");
		}

	}

	@Nested
	class WithAnAbortedRun {

		@Test
		void theAbortsRecordClosesTheInFlightEntryAsFailedWithoutDoublingIt() {
			var ledger = new RunLedger();
			ledger.onProcessEvent(new AgentProcessCreationEvent(process("p-1", "the-goal")));
			var store = new InMemoryTraceStore();
			store.append(record("trace-1", "the-goal", List.of(), false, "Goal 'the-goal' run aborted: 404: Unknown"));

			var service = new RunListingService(ledger, store);
			var listing = service.listing();

			assertThat(listing).hasSize(1);
			assertThat(listing.get(0).runId()).isEqualTo("p-1");
			assertThat(listing.get(0).status()).isEqualTo(RunStatus.FAILED);
		}

		@Test
		void aRefusalForTheSameGoalDoesNotCloseAnInFlightRun() {
			var ledger = new RunLedger();
			ledger.onProcessEvent(new AgentProcessCreationEvent(process("p-1", "the-goal")));
			var store = new InMemoryTraceStore();
			store.append(record("trace-1", "the-goal", List.of(), false, "Run blocked by trust tier: denied"));

			var service = new RunListingService(ledger, store);
			var listing = service.listing();

			assertThat(listing).extracting(RunEntry::runId).containsExactlyInAnyOrder("p-1", "trace-1");
			assertThat(listing).filteredOn((entry) -> "p-1".equals(entry.runId()))
				.extracting(RunEntry::status)
				.containsExactly(RunStatus.RUNNING);
			assertThat(listing).filteredOn((entry) -> "trace-1".equals(entry.runId()))
				.extracting(RunEntry::status)
				.containsExactly(RunStatus.REFUSED);
		}

	}

	@Nested
	class WithRunsFromBothSources {

		@Test
		void theMergedListingIsNewestFirst() {
			var ledger = new RunLedger();
			ledger.onProcessEvent(new AgentProcessCreationEvent(process("p-1", "the-goal")));

			var store = new InMemoryTraceStore();
			store.append(record("trace-1", "older-goal", List.of(), false, "blocked",
					Instant.parse("2020-01-01T00:00:00Z")));

			var service = new RunListingService(ledger, store);

			assertThat(service.listing()).extracting(RunEntry::runId).containsExactly("p-1", "trace-1");
		}

	}

	private static TraceRecord record(String runId, String goal, List<TraceRecord.StepRecord> steps, boolean success,
			String error) {
		return record(runId, goal, steps, success, error, Instant.now());
	}

	private static TraceRecord record(String runId, String goal, List<TraceRecord.StepRecord> steps, boolean success,
			String error, Instant timestamp) {
		return new TraceRecord(runId, timestamp, null, null, goal, "", null, "standard", steps, success, error, null);
	}

	private static AgentProcess process(String id, String goalName) {
		AgentProcess process = mock(AgentProcess.class);
		when(process.getId()).thenReturn(id);
		Goal goal = mock(Goal.class);
		when(goal.getName()).thenReturn(goalName);
		when(process.getGoal()).thenReturn(goal);
		return process;
	}

	private static final class InMemoryTraceStore implements TraceStore {

		private final List<TraceRecord> records = new ArrayList<>();

		@Override
		public void append(TraceRecord record) {
			this.records.add(record);
		}

		@Override
		public ReadResult read() {
			return new ReadResult(List.copyOf(this.records), List.of());
		}

	}

}
