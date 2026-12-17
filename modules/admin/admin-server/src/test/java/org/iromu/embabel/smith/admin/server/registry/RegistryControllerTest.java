/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.registry;

import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RegistryControllerTest {

	@TempDir
	Path dir;

	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		RegistryService registry = new RegistryService(new RegistryStore(this.dir));
		this.mvc = MockMvcBuilders.standaloneSetup(new RegistryController(registry)).build();
	}

	@Test
	void anOperatorRegistersAUrlAndSeesItInTheRegistry() throws Exception {
		this.mvc
			.perform(post("/api/admin/runtimes").contentType("application/json")
				.content("{\"url\":\"http://127.0.0.1:18090/\",\"runtimeId\":\"rt-1\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.identity").value("rt-1"))
			.andExpect(jsonPath("$.url").value("http://127.0.0.1:18090"));

		this.mvc.perform(get("/api/admin/runtimes"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].identity").value("rt-1"))
			.andExpect(jsonPath("$[0].registeredVia[0]").value("MANUAL"));
	}

	@Test
	void aRegistrationWithoutAUrlIsRejected() throws Exception {
		this.mvc.perform(post("/api/admin/runtimes").contentType("application/json").content("{\"url\":\"  \"}"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void removingAnEntryLeavesTheRegistryWithoutIt() throws Exception {
		this.mvc
			.perform(post("/api/admin/runtimes").contentType("application/json")
				.content("{\"url\":\"http://127.0.0.1:18090\",\"runtimeId\":\"rt-1\"}"))
			.andExpect(status().isOk());

		this.mvc.perform(delete("/api/admin/runtimes/rt-1")).andExpect(status().isNoContent());

		this.mvc.perform(get("/api/admin/runtimes")).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
	}

}
