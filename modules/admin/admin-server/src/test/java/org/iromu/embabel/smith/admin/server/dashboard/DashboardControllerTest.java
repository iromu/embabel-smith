/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.dashboard;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import org.iromu.embabel.smith.admin.client.AdminPushPayload;
import org.iromu.embabel.smith.admin.client.RunEntry;
import org.iromu.embabel.smith.admin.client.RunStatus;
import org.iromu.embabel.smith.admin.server.discovery.RunDiscoveryService;
import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.registry.RegistryStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import org.springframework.web.client.RestClient;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DashboardControllerTest {

	@TempDir
	Path dir;

	private RegistryService registry;

	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		this.registry = new RegistryService(new RegistryStore(this.dir));
		DashboardService service = new DashboardService(this.registry, new RunDiscoveryService(RestClient.builder()));
		this.mvc = MockMvcBuilders.standaloneSetup(new DashboardController(service)).build();
	}

	@Test
	void anEmptyFleetDashboardsAsAnEmptyDashboard() throws Exception {
		this.mvc.perform(get("/api/admin/dashboard"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.agents").isEmpty())
			.andExpect(jsonPath("$.runtimesUp").value(0))
			.andExpect(jsonPath("$.runtimesTotal").value(0))
			.andExpect(jsonPath("$.activeRuns").value(0));
	}

	@Test
	void theDashboardCarriesTheAgentsWithTheirRunCounts() throws Exception {
		this.registry.registerSelf(new AdminPushPayload("rt-1", null, List
			.of(new RunEntry("run-1", "briefDone", RunStatus.RUNNING, Instant.parse("2026-12-14T00:00:00Z"), null))));

		this.mvc.perform(get("/api/admin/dashboard"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.agents[0].runtime").value("rt-1"))
			.andExpect(jsonPath("$.agents[0].goal").value("briefDone"))
			.andExpect(jsonPath("$.agents[0].running").value(1))
			.andExpect(jsonPath("$.activeRuns").value(1));
	}

}
