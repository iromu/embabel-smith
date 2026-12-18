/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.discovery;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import org.iromu.embabel.smith.admin.client.AdminPushPayload;
import org.iromu.embabel.smith.admin.client.RunEntry;
import org.iromu.embabel.smith.admin.client.RunStatus;
import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.registry.RegistryStore;
import org.iromu.embabel.smith.admin.server.testsupport.StubRuntimeServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

class RunDiscoveryServiceTest {

	@TempDir
	Path dir;

	private RegistryService registry;

	private RunDiscoveryService discovery;

	@BeforeEach
	void setUp() {
		registry = new RegistryService(new RegistryStore(dir));
		discovery = new RunDiscoveryService(RestClient.builder());
	}

	@Test
	void aMergedBoardCarriesBothSourcesInOneEntryShape() throws IOException {
		try (StubRuntimeServer runtime = new StubRuntimeServer()) {
			runtime.serveJson("/api/admin/runs", """
					[{"runId":"run-pulled","goal":"pulledGoal","status":"RUNNING",
					  "startedAt":"2026-12-14T00:00:10Z","refusalReason":null},
					 {"runId":"run-shared","goal":"pulledSharedGoal","status":"COMPLETED",
					  "startedAt":"2026-12-14T00:00:05Z","refusalReason":null}]""");
			registry.registerManual(runtime.baseUrl(), "rt-1");
			registry.registerSelf(new AdminPushPayload("rt-1", null,
					List.of(new RunEntry("run-shared", "pushedSharedGoal", RunStatus.COMPLETED,
							Instant.parse("2026-12-14T00:00:05Z"), null),
							new RunEntry("run-pushed", "pushedGoal", RunStatus.FAILED,
									Instant.parse("2026-12-14T00:00:00Z"), "boom"))));

			RunBoard board = discovery.boardFor(registry.find("rt-1"));

			assertThat(board.pulled()).isTrue();
			assertThat(board.runs()).extracting(RunEntry::runId)
				.containsExactlyInAnyOrder("run-pulled", "run-shared", "run-pushed");
			// The pull is authoritative per run: the shared run carries the pulled goal.
			assertThat(board.runs()).filteredOn((run) -> "run-shared".equals(run.runId()))
				.singleElement()
				.extracting(RunEntry::goal)
				.isEqualTo("pulledSharedGoal");
		}
	}

	@Test
	void aPushOnlyRuntimeShowsItsPushedRuns() {
		registry.registerSelf(new AdminPushPayload("rt-2", null,
				List.of(new RunEntry("run-1", "goal", RunStatus.RUNNING, Instant.now(), null))));

		RunBoard board = discovery.boardFor(registry.find("rt-2"));

		assertThat(board.pulled()).isFalse();
		assertThat(board.asOf()).isNotNull();
		assertThat(board.runs()).singleElement().extracting(RunEntry::runId).isEqualTo("run-1");
	}

	@Test
	void anUnreachableRuntimeFallsBackToItsPushedRuns() throws IOException {
		try (StubRuntimeServer runtime = new StubRuntimeServer()) {
			runtime.serveJson("/api/admin/runs", "[]");
			registry.registerManual(runtime.baseUrl(), "rt-3");
			registry.registerSelf(new AdminPushPayload("rt-3", null,
					List.of(new RunEntry("run-1", "goal", RunStatus.RUNNING, Instant.now(), null))));
			runtime.close();

			RunBoard board = discovery.boardFor(registry.find("rt-3"));

			assertThat(board.pulled()).isFalse();
			assertThat(board.runs()).singleElement().extracting(RunEntry::runId).isEqualTo("run-1");
		}
	}

}
