/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.discovery;

import java.time.Instant;
import java.util.List;

import org.iromu.embabel.smith.admin.client.AdminPushPayload;
import org.iromu.embabel.smith.admin.client.RunEntry;
import org.iromu.embabel.smith.admin.client.RunStatus;
import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.testsupport.StubRuntimeServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RunBoardControllerTest {

	private RegistryService registry;

	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		this.registry = new RegistryService();
		RunBoardCache boards = new RunBoardCache(this.registry, new RunDiscoveryService(RestClient.builder()));
		this.mvc = MockMvcBuilders.standaloneSetup(new RunBoardController(this.registry, boards)).build();
	}

	@Test
	void aBoardCarriesTheRuntimeListedRuns() throws Exception {
		try (StubRuntimeServer runtime = new StubRuntimeServer()) {
			runtime.serveJson("/api/admin/runs", """
					[{"runId":"run-1","goal":"briefDone","status":"RUNNING",
					 "startedAt":"2026-12-14T00:00:00Z","refusalReason":null}]""");
			this.registry.registerManual(runtime.baseUrl(), "rt-1");

			this.mvc.perform(get("/api/admin/runtimes/rt-1/runs"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.runtime").value("rt-1"))
				.andExpect(jsonPath("$.pulled").value(true))
				.andExpect(jsonPath("$.runs[0].runId").value("run-1"))
				.andExpect(jsonPath("$.runs[0].goal").value("briefDone"));
		}
	}

	@Test
	void anUnknownRuntimeHasNoBoard() throws Exception {
		this.mvc.perform(get("/api/admin/runtimes/nope/runs")).andExpect(status().isNotFound());
	}

	@Test
	void aPushOnlyRuntimeShowsItsPushedRuns() throws Exception {
		this.registry.registerSelf(new AdminPushPayload("rt-2", null, List
			.of(new RunEntry("run-9", "briefDone", RunStatus.REFUSED, Instant.parse("2026-12-14T00:00:00Z"), null))));

		this.mvc.perform(get("/api/admin/runtimes/rt-2/runs"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.pulled").value(false))
			.andExpect(jsonPath("$.runs[0].runId").value("run-9"))
			.andExpect(jsonPath("$.runs[0].status").value("REFUSED"));
	}

	@Test
	void theFleetListingCarriesEveryRuntimeBoardInRegistryOrder() throws Exception {
		try (StubRuntimeServer runtime = new StubRuntimeServer()) {
			runtime.serveJson("/api/admin/runs", """
					[{"runId":"run-1","goal":"briefDone","status":"RUNNING",
					 "startedAt":"2026-12-14T00:00:00Z","refusalReason":null}]""");
			this.registry.registerManual(runtime.baseUrl(), "rt-1");
			this.registry.registerSelf(new AdminPushPayload("rt-2", null, List.of(new RunEntry("run-9", "sumDone",
					RunStatus.COMPLETED, Instant.parse("2026-12-14T00:00:01Z"), null))));

			this.mvc.perform(get("/api/admin/runs"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].runtime").value("rt-1"))
				.andExpect(jsonPath("$[0].pulled").value(true))
				.andExpect(jsonPath("$[0].runs[0].runId").value("run-1"))
				.andExpect(jsonPath("$[1].runtime").value("rt-2"))
				.andExpect(jsonPath("$[1].pulled").value(false))
				.andExpect(jsonPath("$[1].runs[0].runId").value("run-9"));
		}
	}

}
