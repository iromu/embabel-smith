/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.registry;

import java.nio.file.Path;

import org.iromu.embabel.smith.admin.client.AdminRunPusher;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RegistrationControllerTest {

	@TempDir
	Path dir;

	private RegistryService registry;

	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		this.registry = new RegistryService(new RegistryStore(this.dir));
		this.mvc = MockMvcBuilders.standaloneSetup(new RegistrationController(this.registry)).build();
	}

	@Test
	void aPushedSnapshotLandsInTheRegistryWithAnAsOfStamp() throws Exception {
		String payload = """
				{"runtimeId":"rt-9","runs":[{"runId":"run-1","goal":"briefDone","status":"RUNNING",
				 "startedAt":"2026-12-14T00:00:00Z","refusalReason":null}]}""";

		this.mvc.perform(post(AdminRunPusher.PUSH_PATH).contentType("application/json").content(payload))
			.andExpect(status().isOk());

		assertThat(this.registry.list()).singleElement().satisfies((entry) -> {
			assertThat(entry.identity()).isEqualTo("rt-9");
			assertThat(entry.pushedRuns()).singleElement().satisfies((run) -> {
				assertThat(run.runId()).isEqualTo("run-1");
				assertThat(run.goal()).isEqualTo("briefDone");
			});
			assertThat(entry.pushedAt()).isNotNull();
		});
	}

	@Test
	void aSecondPushFromTheSameRuntimeDoesNotDuplicateTheEntry() throws Exception {
		String payload = """
				{"runtimeId":"rt-9","runs":[]}""";

		this.mvc.perform(post(AdminRunPusher.PUSH_PATH).contentType("application/json").content(payload))
			.andExpect(status().isOk());
		this.mvc.perform(post(AdminRunPusher.PUSH_PATH).contentType("application/json").content(payload))
			.andExpect(status().isOk());

		assertThat(this.registry.list()).hasSize(1);
	}

}
