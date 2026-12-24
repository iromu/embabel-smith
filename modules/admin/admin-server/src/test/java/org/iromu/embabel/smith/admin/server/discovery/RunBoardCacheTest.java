/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.discovery;

import java.io.IOException;
import java.util.List;

import org.iromu.embabel.smith.admin.client.AdminPushPayload;
import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.testsupport.StubRuntimeServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

class RunBoardCacheTest {

	private RegistryService registry;

	private RunBoardCache boards;

	@BeforeEach
	void setUp() {
		this.registry = new RegistryService();
		this.boards = new RunBoardCache(this.registry, new RunDiscoveryService(RestClient.builder()));
	}

	private static final String ONE_RUN = """
			[{"runId":"run-1","goal":"briefDone","status":"RUNNING",
			 "startedAt":"2026-12-14T00:00:00Z","refusalReason":null}]""";

	@Nested
	class TheRefresh {

		@Test
		void refreshCachesEveryRegisteredRuntimeBoard() throws IOException {
			try (StubRuntimeServer runtime = new StubRuntimeServer()) {
				runtime.serveJson("/api/admin/runs", ONE_RUN);
				registry.registerManual(runtime.baseUrl(), "rt-1");

				boards.refresh();

				RunBoard board = boards.boardFor(registry.find("rt-1"));
				assertThat(board.pulled()).isTrue();
				assertThat(board.runs()).singleElement().satisfies((run) -> assertThat(run.runId()).isEqualTo("run-1"));
			}
		}

		@Test
		void aCachedBoardServesAfterTheRuntimeGoesAway() throws IOException {
			StubRuntimeServer runtime = new StubRuntimeServer();
			runtime.serveJson("/api/admin/runs", ONE_RUN);
			registry.registerManual(runtime.baseUrl(), "rt-1");
			boards.refresh();
			runtime.close();

			RunBoard board = boards.boardFor(registry.find("rt-1"));

			assertThat(board.pulled()).isTrue();
			assertThat(board.runs()).hasSize(1);
		}

		@Test
		void aFailedPullStillCachesThePushedBoard() {
			registry.registerManual("http://127.0.0.1:1", "rt-dead");

			boards.refresh();

			RunBoard board = boards.boardFor(registry.find("rt-dead"));
			assertThat(board.pulled()).isFalse();
			assertThat(board.runs()).isEmpty();
		}

	}

	@Nested
	class TheReads {

		@Test
		void aMissPullsDirectlyUntilTheRefreshCoversIt() throws IOException {
			try (StubRuntimeServer runtime = new StubRuntimeServer()) {
				runtime.serveJson("/api/admin/runs", ONE_RUN);
				registry.registerManual(runtime.baseUrl(), "rt-1");

				assertThat(boards.boardFor(registry.find("rt-1")).pulled()).isTrue();

				boards.refresh();
				runtime.close();

				assertThat(boards.boardFor(registry.find("rt-1")).pulled()).isTrue();
			}
		}

		@Test
		void theFleetBoardsCoverTheRegistryAndDropARemovedRuntime() throws IOException {
			try (StubRuntimeServer runtime = new StubRuntimeServer()) {
				runtime.serveJson("/api/admin/runs", ONE_RUN);
				registry.registerManual(runtime.baseUrl(), "rt-1");
				registry.registerSelf(new AdminPushPayload("rt-2", null, List.of()));

				assertThat(boards.fleetBoards()).hasSize(2);

				registry.remove("rt-1");
				boards.refresh();

				assertThat(boards.fleetBoards()).singleElement().satisfies((board) -> {
					assertThat(board.runtime()).isEqualTo("rt-2");
					assertThat(board.pulled()).isFalse();
				});
			}
		}

	}

}
