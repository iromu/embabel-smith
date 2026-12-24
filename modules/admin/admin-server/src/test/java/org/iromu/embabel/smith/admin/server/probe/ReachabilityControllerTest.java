/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.probe;

import java.util.List;

import org.iromu.embabel.smith.admin.client.AdminPushPayload;
import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReachabilityControllerTest {

	private RegistryService registry;

	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		this.registry = new RegistryService();
		ReachabilityHistory history = new ReachabilityHistory();
		history.record("rt-1", true);
		history.record("rt-1", false);
		this.mvc = MockMvcBuilders.standaloneSetup(new ReachabilityController(this.registry, history)).build();
	}

	@Test
	void theTransitionsOfARegisteredRuntimeAreListedOldestFirst() throws Exception {
		this.registry.registerSelf(new AdminPushPayload("rt-1", null, List.of()));

		this.mvc.perform(get("/api/admin/runtimes/rt-1/transitions"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].reachable").value(true))
			.andExpect(jsonPath("$[0].at").isNotEmpty())
			.andExpect(jsonPath("$[1].reachable").value(false));
	}

	@Test
	void anUnknownRuntimeHasNoTransitions() throws Exception {
		this.mvc.perform(get("/api/admin/runtimes/nope/transitions")).andExpect(status().isNotFound());
	}

}
