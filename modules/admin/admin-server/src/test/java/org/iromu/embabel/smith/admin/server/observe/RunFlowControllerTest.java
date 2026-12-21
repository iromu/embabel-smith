/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.observe;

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
import org.springframework.web.client.RestClient;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RunFlowControllerTest {

	@TempDir
	Path dir;

	private RegistryService registry;

	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		this.registry = new RegistryService(new RegistryStore(this.dir));
		RunObservationService observation = new RunObservationService(this.registry,
				new RunDiscoveryService(RestClient.builder()), RestClient.builder());
		this.mvc = MockMvcBuilders.standaloneSetup(new RunFlowController(this.registry, observation)).build();
	}

	@Test
	void aRefusedRunFlowsAsARefusalWithItsTierNamed() throws Exception {
		this.registry.registerSelf(new AdminPushPayload("rt-2", null, List.of(new RunEntry("run-9", "briefDone",
				RunStatus.REFUSED, Instant.parse("2026-12-14T00:00:00Z"),
				"Run blocked by trust tier: pack 'arithmetic' declares tool group(s) [math] that require a "
						+ "higher trust tier (granted: standard). Re-run with the higher tier to allow these steps."))));

		this.mvc.perform(get("/api/admin/runtimes/rt-2/runs/run-9/flow"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.runId").value("run-9"))
			.andExpect(jsonPath("$.status").value("refused"))
			.andExpect(jsonPath("$.signals[0].kind").value("TIER_REFUSAL"))
			.andExpect(jsonPath("$.signals[0].tier").value("standard"));
	}

	@Test
	void anUnknownRuntimeHasNoFlow() throws Exception {
		this.mvc.perform(get("/api/admin/runtimes/nope/runs/run-1/flow")).andExpect(status().isNotFound());
	}

}
