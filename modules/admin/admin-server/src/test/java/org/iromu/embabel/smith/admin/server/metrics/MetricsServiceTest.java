/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.metrics;

import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.iromu.embabel.smith.admin.client.AdminPushPayload;
import org.iromu.embabel.smith.admin.server.discovery.RunBoardCache;
import org.iromu.embabel.smith.admin.server.discovery.RunDiscoveryService;
import org.iromu.embabel.smith.admin.server.observe.RunObservationService;
import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.registry.RuntimeInventory;
import org.iromu.embabel.smith.admin.server.testsupport.StubRuntimeServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

class MetricsServiceTest {

	private RegistryService registry;

	private RunBoardCache boards;

	private RunObservationService observation;

	private MetricsService metrics;

	@BeforeEach
	void setUp() {
		this.registry = new RegistryService();
		var builder = RestClient.builder();
		this.boards = new RunBoardCache(this.registry, new RunDiscoveryService(builder));
		this.observation = new RunObservationService(this.registry, this.boards, builder);
		this.metrics = new MetricsService(this.registry, this.boards, this.observation);
	}

	private static String runJson(String runId, String status, Instant startedAt) {
		return """
				[{"runId":"%s","goal":"briefDone","status":"%s",
				 "startedAt":"%s","refusalReason":null}]""".formatted(runId, status, startedAt);
	}

	@Nested
	class TheSamplingLoop {

		@Test
		void oneSampleCarriesTheGaugesOfEveryRunInFlight() throws IOException {
			try (StubRuntimeServer runtime = new StubRuntimeServer()) {
				runtime.serveJson("/api/admin/runs", runJson("run-1", "RUNNING", Instant.now()));
				runtime.serveSseOpen("/events/process/run-1", List.of("event: agent-process-event\n"
						+ "data: {\"type\":\"AgentProcessCreationEvent\",\"processId\":\"run-1\"}\n\n"));
				registry.registerManual(runtime.baseUrl(), "rt-1");
				// Warm the subscription the sample reads, as the canvas would: the gauge
				// counts the arrival once the stream has fed the flow.
				await(() -> observation.observe("rt-1", "run-1").eventsLastMinute(), (events) -> events >= 1);

				metrics.sample();
				MetricsView view = metrics.view();

				assertThat(view.samples()).singleElement().satisfies((sample) -> {
					assertThat(sample.activeRuns()).isEqualTo(1);
					assertThat(sample.eventsPerMinute()).isGreaterThanOrEqualTo(1);
				});
			}
		}

		@Test
		void theRingKeepsTheLastHourOfSamples() {
			registry.registerSelf(new AdminPushPayload("rt-2", null, List.of()));

			for (int i = 0; i < 725; i++) {
				metrics.sample();
			}

			assertThat(metrics.view().samples()).hasSize(720);
		}

	}

	@Nested
	class InMemory {

		// The ruling: nothing is written to disk, so a restarted service rings empty.
		@Test
		void aRestartedServiceStartsTheRingEmpty() {
			MetricsService restarted = new MetricsService(registry, boards, observation);

			assertThat(restarted.view().samples()).isEmpty();
		}

	}

	@Nested
	class TheServedView {

		@Test
		void tilesReadTheFleetAndTheLastHourOfFailures() throws IOException {
			try (StubRuntimeServer runtime = new StubRuntimeServer()) {
				runtime.serveJson("/api/admin/runs",
						"""
								[{"runId":"run-f","goal":"briefDone","status":"FAILED",
								 "startedAt":"%s","refusalReason":null},
								 {"runId":"run-r","goal":"briefDone","status":"RUNNING",
								 "startedAt":"%s","refusalReason":null},
								 {"runId":"run-o","goal":"sumDone","status":"COMPLETED",
								 "startedAt":"%s","refusalReason":null}]""".formatted(
								Instant.now().minus(30, ChronoUnit.MINUTES), Instant.now().minus(1, ChronoUnit.MINUTES),
								Instant.now().minus(2, ChronoUnit.HOURS)));
				registry.registerManual(runtime.baseUrl(), "rt-1");
				registry.recordProbe("rt-1", true,
						new RuntimeInventory("smith", List.of(), List.of(), List.of(), List.of(), List.of()));
				registry.registerSelf(new AdminPushPayload("rt-2", null, List.of()));

				metrics.sample();
				MetricsView view = metrics.view();

				assertThat(view.tiles().runtimesUp()).isEqualTo(1);
				assertThat(view.tiles().runtimesTotal()).isEqualTo(2);
				assertThat(view.tiles().failedLastHour()).as("the failure of half an hour ago still counts")
					.isEqualTo(1);
			}
		}

		@Test
		void theRunsSeriesBucketsByTheStartedMinute() throws IOException {
			try (StubRuntimeServer runtime = new StubRuntimeServer()) {
				Instant minute = Instant.now().truncatedTo(ChronoUnit.MINUTES).minus(2, ChronoUnit.MINUTES);
				runtime.serveJson("/api/admin/runs", """
						[{"runId":"run-a","goal":"briefDone","status":"COMPLETED",
						 "startedAt":"%s","refusalReason":null},
						 {"runId":"run-b","goal":"briefDone","status":"FAILED",
						 "startedAt":"%s","refusalReason":null}]""".formatted(minute.plusSeconds(10),
						minute.plusSeconds(40)));
				registry.registerManual(runtime.baseUrl(), "rt-1");

				MetricsView view = metrics.view();

				assertThat(view.runs()).anySatisfy((bucket) -> {
					assertThat(bucket.minute()).isEqualTo(minute);
					assertThat(bucket.started()).isEqualTo(2);
					assertThat(bucket.failed()).isEqualTo(1);
				});
			}
		}

	}

	private static void await(Supplier<Integer> supplier, Predicate<Integer> done) {
		long deadline = System.currentTimeMillis() + 5000;
		int value = supplier.get();
		while (!done.test(value) && System.currentTimeMillis() < deadline) {
			try {
				Thread.sleep(25);
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				break;
			}
			value = supplier.get();
		}
	}

}
