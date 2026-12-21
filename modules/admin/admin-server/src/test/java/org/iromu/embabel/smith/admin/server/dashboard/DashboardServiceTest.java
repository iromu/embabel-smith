/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.dashboard;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import org.iromu.embabel.smith.admin.client.AdminPushPayload;
import org.iromu.embabel.smith.admin.client.RunEntry;
import org.iromu.embabel.smith.admin.client.RunStatus;
import org.iromu.embabel.smith.admin.server.discovery.RunDiscoveryService;
import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.registry.RegistryStore;
import org.iromu.embabel.smith.admin.server.registry.RuntimeInventory;
import org.iromu.embabel.smith.admin.server.testsupport.StubRuntimeServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

class DashboardServiceTest {

	@TempDir
	Path dir;

	private RegistryService registry;

	private DashboardService dashboard;

	@BeforeEach
	void setUp() {
		this.registry = new RegistryService(new RegistryStore(this.dir));
		this.dashboard = new DashboardService(this.registry, new RunDiscoveryService(RestClient.builder()));
	}

	private static RunEntry run(String runId, String goal, RunStatus status, String startedAt) {
		return new RunEntry(runId, goal, status, Instant.parse(startedAt), null);
	}

	@Nested
	class GroupingTheListing {

		@Test
		void runsGroupByGoalWithTheirCountsAndTheNewestRunHeading() throws IOException {
			try (StubRuntimeServer runtime = new StubRuntimeServer()) {
				runtime.serveJson("/api/admin/runs", """
						[{"runId":"run-1","goal":"briefDone","status":"RUNNING",
						 "startedAt":"2026-12-14T00:00:02Z","refusalReason":null},
						 {"runId":"run-2","goal":"briefDone","status":"COMPLETED",
						 "startedAt":"2026-12-14T00:00:01Z","refusalReason":null},
						 {"runId":"run-3","goal":"explainDone","status":"FAILED",
						 "startedAt":"2026-12-14T00:00:00Z","refusalReason":null},
						 {"runId":"run-4","goal":"sumDone","status":"COMPLETED",
						 "startedAt":"2026-12-14T00:00:00Z","refusalReason":null}]""");
				registry.registerManual(runtime.baseUrl(), "rt-1");

				DashboardView view = dashboard.dashboard();

				assertThat(view.agents()).first().satisfies((agent) -> {
					assertThat(agent.goal()).isEqualTo("briefDone");
					assertThat(agent.running()).isEqualTo(1);
					assertThat(agent.completed()).isEqualTo(1);
					assertThat(agent.failed()).isZero();
					assertThat(agent.lastRunId()).isEqualTo("run-1");
				});
				assertThat(view.agents()).anySatisfy((agent) -> {
					assertThat(agent.goal()).isEqualTo("explainDone");
					assertThat(agent.failed()).isEqualTo(1);
				});
				assertThat(view.activeRuns()).isEqualTo(1);
				assertThat(view.runtimesTotal()).isEqualTo(1);
			}
		}

		@Test
		void aRunWhoseGoalIsNotYetNamedFeedsNoAgentButCountsAsActive() throws IOException {
			try (StubRuntimeServer runtime = new StubRuntimeServer()) {
				runtime.serveJson("/api/admin/runs", """
						[{"runId":"run-1","goal":null,"status":"RUNNING",
						 "startedAt":"2026-12-14T00:00:00Z","refusalReason":null}]""");
				registry.registerManual(runtime.baseUrl(), "rt-1");

				DashboardView view = dashboard.dashboard();

				assertThat(view.agents()).isEmpty();
				assertThat(view.activeRuns()).isEqualTo(1);
			}
		}

	}

	@Nested
	class TheServedInventory {

		@Test
		void anAgentTheRuntimeServesButHasNeverRunStillReadsAsServed() throws IOException {
			try (StubRuntimeServer runtime = new StubRuntimeServer()) {
				runtime.serveJson("/api/admin/runs", "[]");
				registry.registerManual(runtime.baseUrl(), "rt-1");
				registry.recordProbe("rt-1", true, new RuntimeInventory("smith", List.of("briefDone", "neverRunGoal"),
						List.of(), List.of(), List.of(), List.of()));

				DashboardView view = dashboard.dashboard();

				assertThat(view.agents()).anySatisfy((agent) -> {
					assertThat(agent.goal()).isEqualTo("neverRunGoal");
					assertThat(agent.running()).isZero();
					assertThat(agent.completed()).isZero();
					assertThat(agent.failed()).isZero();
					assertThat(agent.lastRunAt()).isNull();
					assertThat(agent.reachable()).isTrue();
				});
				assertThat(view.runtimesUp()).isEqualTo(1);
			}
		}

	}

	@Nested
	class ThePushDirection {

		@Test
		void aPushOnlyRuntimeDashboardsItsPushedRuns() {
			registry.registerSelf(new AdminPushPayload("rt-2", null,
					List.of(run("run-9", "briefDone", RunStatus.RUNNING, "2026-12-14T00:00:00Z"))));

			DashboardView view = dashboard.dashboard();

			assertThat(view.agents()).singleElement().satisfies((agent) -> {
				assertThat(agent.runtime()).isEqualTo("rt-2");
				assertThat(agent.goal()).isEqualTo("briefDone");
				assertThat(agent.running()).isEqualTo(1);
			});
		}

		@Test
		void onlyReachableRuntimesCountUp() {
			registry.registerSelf(new AdminPushPayload("rt-2", null, List.of()));
			registry.recordProbe("rt-2", true,
					new RuntimeInventory("smith", List.of(), List.of(), List.of(), List.of(), List.of()));
			registry.registerSelf(new AdminPushPayload("rt-3", null, List.of()));

			DashboardView view = dashboard.dashboard();

			assertThat(view.runtimesUp()).isEqualTo(1);
			assertThat(view.runtimesTotal()).isEqualTo(2);
		}

	}

}
