/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.observe;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.time.Instant;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.iromu.embabel.smith.admin.client.AdminPushPayload;
import org.iromu.embabel.smith.admin.client.RunEntry;
import org.iromu.embabel.smith.admin.client.RunStatus;
import org.iromu.embabel.smith.admin.server.discovery.RunDiscoveryService;
import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.registry.RegistryStore;
import org.iromu.embabel.smith.admin.server.testsupport.StubRuntimeServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

class RunObservationServiceTest {

	@TempDir
	Path dir;

	private RegistryService registry;

	private RunObservationService observation;

	@BeforeEach
	void setUp() {
		registry = new RegistryService(new RegistryStore(dir));
		observation = new RunObservationService(registry, new RunDiscoveryService(RestClient.builder()),
				RestClient.builder());
	}

	private static String event(String json) {
		return "event: agent-process-event\ndata: " + json.replaceAll("\\s*\n\\s*", " ") + "\n\n";
	}

	@Nested
	class BufferedStream {

		@Test
		void aLateObserverSeesTheStepsExecutedBeforeConnecting() throws IOException {
			try (StubRuntimeServer runtime = new StubRuntimeServer()) {
				runtime.serveSse("/events/process/run-1", List.of(event("""
						{"type":"AgentProcessCreationEvent","processId":"run-1",
						 "timestamp":"2026-12-14T00:00:00Z"}"""), event("""
						{"type":"AgentProcessPlanFormulatedEvent","timestamp":"2026-12-14T00:00:01Z",
						 "plan":{"actions":[{"name":"s1"},{"name":"s2"},{"name":"s3"}]}}"""), event("""
						{"type":"ActionExecutionStartEvent","timestamp":"2026-12-14T00:00:02Z",
						 "action":{"name":"s1"}}"""), event("""
						{"type":"ActionExecutionResultEvent","timestamp":"2026-12-14T00:00:03Z",
						 "action":{"name":"s1"},"actionStatus":{"status":"SUCCEEDED"}}"""), event("""
						{"type":"ActionExecutionStartEvent","timestamp":"2026-12-14T00:00:04Z",
						 "action":{"name":"s2"}}"""), event("""
						{"type":"ActionExecutionResultEvent","timestamp":"2026-12-14T00:00:05Z",
						 "action":{"name":"s2"},"actionStatus":{"status":"SUCCEEDED"}}"""), event("""
						{"type":"AgentProcessCompletedEvent","timestamp":"2026-12-14T00:00:06Z"}""")));
				registry.registerManual(runtime.baseUrl(), "rt-1");

				RunFlowView view = await(() -> observation.observe("rt-1", "run-1"),
						(seen) -> "completed".equals(seen.status()) && !seen.live());

				assertThat(view.planStepCount()).isEqualTo(3);
				assertThat(view.completedSteps()).isEqualTo(2);
				assertThat(view.steps()).extracting(RunFlowView.StepView::name).containsExactly("s1", "s2", "s3");
				assertThat(view.steps()).extracting(RunFlowView.StepView::state)
					.containsExactly("completed", "completed", "pending");
				assertThat(view.steps()).extracting(RunFlowView.StepView::startMillis)
					.as("the timeline reads each step's start as an offset from the run's start")
					.containsExactly(2000L, 4000L, null);
				assertThat(view.steps()).extracting(RunFlowView.StepView::endMillis)
					.containsExactly(3000L, 5000L, null);
				assertThat(view.live()).isFalse();
			}
		}

		@Test
		void theFlowGaugeCountsTheEventsTheStreamCarried() throws IOException {
			try (StubRuntimeServer runtime = new StubRuntimeServer()) {
				runtime.serveSse("/events/process/run-2", List.of(event("""
						{"type":"AgentProcessCreationEvent","processId":"run-2",
						 "timestamp":"2026-12-14T00:00:00Z"}"""), event("""
						{"type":"ActionExecutionStartEvent","timestamp":"2026-12-14T00:00:01Z",
						 "action":{"name":"s1"}}""")));
				registry.registerManual(runtime.baseUrl(), "rt-1");

				RunFlowView view = await(() -> observation.observe("rt-1", "run-2"), (seen) -> !seen.steps().isEmpty());

				assertThat(view.eventsLastMinute()).as("the gauge reads event arrivals, and the stream carried two")
					.isGreaterThanOrEqualTo(1);
				assertThat(view.lastEventAt()).isNotNull();
			}
		}

	}

	@Nested
	class SeededFromTheListing {

		@Test
		void aRefusalSeedsTheFlowAsARefusalNotAProgress() {
			registry.registerSelf(new AdminPushPayload("rt-2", null, List.of(new RunEntry("run-9", "briefDone",
					RunStatus.REFUSED, Instant.parse("2026-12-14T00:00:00Z"),
					"Run blocked by trust tier: pack 'arithmetic' declares tool group(s) [math] that require "
							+ "a higher trust tier (granted: standard). Re-run with the higher tier to allow these steps."))));

			RunFlowView view = observation.observe("rt-2", "run-9");

			assertThat(view.status()).isEqualTo("refused");
			assertThat(view.signals()).singleElement().satisfies((signal) -> {
				assertThat(signal.kind()).isEqualTo(SignalKind.TIER_REFUSAL);
				assertThat(signal.tier()).isEqualTo("standard");
			});
			assertThat(view.live()).isFalse();
			assertThat(view.eventsLastMinute()).as("a refusal seeded from the listing carries no stream arrivals")
				.isZero();
			assertThat(view.lastEventAt()).isNull();
		}

		@Test
		void aRunningRunSeedsTheGoalTheListingCarries() {
			registry.registerSelf(new AdminPushPayload("rt-6", null, List.of(new RunEntry("run-6", "briefDone",
					RunStatus.RUNNING, Instant.parse("2026-12-14T00:00:00Z"), null))));

			RunFlowView view = observation.observe("rt-6", "run-6");

			assertThat(view.goal()).as("the runhead names the goal a running run carries").isEqualTo("briefDone");
			assertThat(view.status()).isEqualTo("running");
			assertThat(view.live()).isFalse();
		}

		@Test
		void aSeededTerminalRunCarriesTheStepsItsTraceRecorded() throws IOException {
			try (StubRuntimeServer runtime = new StubRuntimeServer()) {
				runtime.serveJson("/api/admin/runs/run-5/steps",
						"[{\"name\":\"s1\",\"status\":\"completed\",\"durationMs\":1500},"
								+ "{\"name\":\"s2\",\"status\":\"failed\",\"durationMs\":2500}]");
				registry.registerSelf(new AdminPushPayload("rt-5", runtime.baseUrl(), List.of(new RunEntry("run-5",
						"explainDone", RunStatus.FAILED, Instant.parse("2026-12-14T00:00:00Z"), null))));

				RunFlowView view = observation.observe("rt-5", "run-5");

				assertThat(view.status()).isEqualTo("failed");
				assertThat(view.planStepCount()).isEqualTo(2);
				assertThat(view.completedSteps()).isEqualTo(1);
				assertThat(view.steps()).extracting(RunFlowView.StepView::name).containsExactly("s1", "s2");
				assertThat(view.steps()).extracting(RunFlowView.StepView::state).containsExactly("completed", "failed");
				assertThat(view.steps()).extracting(RunFlowView.StepView::startMillis)
					.as("the trace carries no start time, so the recorded durations stack into offsets")
					.containsExactly(0L, 1500L);
				assertThat(view.steps()).extracting(RunFlowView.StepView::endMillis).containsExactly(1500L, 4000L);
			}
		}

	}

	@Nested
	class ConvergedFromTheListing {

		@Test
		void aListedFailureClosesAFlowTheStreamNeverWill() {
			registry.registerSelf(new AdminPushPayload("rt-3", null, List.of(new RunEntry("run-7", "explainDone",
					RunStatus.RUNNING, Instant.parse("2026-12-14T00:00:00Z"), null))));

			RunFlowView opening = observation.observe("rt-3", "run-7");
			assertThat(opening.status()).isEqualTo("running");
			assertThat(opening.goal()).isEqualTo("explainDone");

			registry.registerSelf(new AdminPushPayload("rt-3", null, List.of(new RunEntry("run-7", "explainDone",
					RunStatus.FAILED, Instant.parse("2026-12-14T00:00:00Z"), null))));

			RunFlowView settled = observation.observe("rt-3", "run-7");
			assertThat(settled.status()).isEqualTo("failed");
			assertThat(settled.live()).isFalse();
			assertThat(settled.signals()).singleElement().satisfies((signal) -> {
				assertThat(signal.kind()).isEqualTo(SignalKind.RUN_ERROR);
			});
		}

	}

	@Nested
	class TheReaderEndsItself {

		@Test
		void aConvergedFlowEndsItsReaderWithoutAnyoneDisconnecting() throws Exception {
			try (StubRuntimeServer runtime = new StubRuntimeServer()) {
				runtime.serveSseOpen("/events/process/run-8", List.of(event("""
						{"type":"ActionExecutionStartEvent","timestamp":"2026-12-14T00:00:00Z",
						 "action":{"name":"s1"}}""")));
				registry.registerManual(runtime.baseUrl(), "rt-8");

				RunFlowView opening = observation.observe("rt-8", "run-8");
				assertThat(opening.live()).as("the run is in flight over the held-open stream").isTrue();

				registry.registerSelf(new AdminPushPayload("rt-8", null, List.of(new RunEntry("run-8", "explainDone",
						RunStatus.FAILED, Instant.parse("2026-12-14T00:00:00Z"), null))));

				RunFlowView settled = observation.observe("rt-8", "run-8");
				assertThat(settled.status()).isEqualTo("failed");

				assertThat(readerThreadGone("admin-sse-run-8", 8000))
					.as("the reader must end its own stream once the flow is terminal; a disconnect "
							+ "from this thread would deadlock against its blocked read")
					.isTrue();
			}
		}

		private static boolean readerThreadGone(String name, long millis) throws InterruptedException {
			long deadline = System.currentTimeMillis() + millis;
			while (System.currentTimeMillis() < deadline) {
				boolean alive = Thread.getAllStackTraces()
					.keySet()
					.stream()
					.anyMatch((thread) -> thread.getName().equals(name) && thread.isAlive());
				if (!alive) {
					return true;
				}
				Thread.sleep(100);
			}
			return false;
		}

	}

	@Nested
	class LazyReconnectOnPoll {

		@Test
		void aStreamThatDiedTeachingNothingIsRebuiltByTheNextObservation() throws IOException {
			try (StubRuntimeServer runtime = new StubRuntimeServer()) {
				registry.registerManual(runtime.baseUrl(), "rt-9");

				RunFlowView opening = observation.observe("rt-9", "run-ghost");
				assertThat(opening.live()).as("the subscription opens its stream on observation").isTrue();

				await(() -> observation.observe("rt-9", "run-ghost"), (view) -> !view.live());

				RunFlowView rebuilt = await(() -> observation.observe("rt-9", "run-ghost"), (view) -> view.live());
				assertThat(rebuilt.live())
					.as("a dead stream that taught the flow nothing is rebuilt by the "
							+ "next observation, not handed back")
					.isTrue();
			}
		}

	}

	private static RunFlowView await(Supplier<RunFlowView> supplier, Predicate<RunFlowView> done) {
		long deadline = System.currentTimeMillis() + 5000;
		RunFlowView view = supplier.get();
		while (!done.test(view) && System.currentTimeMillis() < deadline) {
			try {
				Thread.sleep(25);
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				break;
			}
			view = supplier.get();
		}
		return view;
	}

}
