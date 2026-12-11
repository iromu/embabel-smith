/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.iromu.embabel.smith.common.model.ActionStepSpec;
import org.iromu.embabel.smith.common.model.AgentSpec;
import org.iromu.embabel.smith.common.model.AgentSpecManifest;
import org.iromu.embabel.smith.common.model.AgentsPack;
import org.iromu.embabel.smith.common.model.DynamicTypeDef;
import org.iromu.embabel.smith.common.model.GoalStepSpec;
import org.iromu.embabel.smith.runtime.trace.JsonlTraceStore;
import org.iromu.embabel.smith.studio.rest.dto.StoredAgentsPackInfo;
import org.iromu.embabel.smith.studio.rest.dto.StoredAgentsPackResponse;
import org.iromu.embabel.smith.studio.storage.StorageContext;
import org.iromu.embabel.smith.studio.storage.StorageSettings;
import org.iromu.embabel.smith.studio.storage.StorageSettingsService;
import org.iromu.embabel.smith.studio.store.ProcessStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests for the agents-pack store surface: the list and load-by-name endpoints
 * over a real in-memory H2 binding, so the record-to-DTO mapping, the name-to-highest-
 * version resolution, and the structured error are exercised end to end.
 */
class AgentsPackControllerTest {

	@TempDir
	Path root;

	private StorageContext context;

	private ProcessStore store;

	private AgentsPackController controller;

	@AfterEach
	void cleanup() {
		if (context != null) {
			context.shutdown();
		}
	}

	@BeforeEach
	void bindInMemoryStore() {
		StorageSettingsService settingsService = new StorageSettingsService(root);
		context = new StorageContext(settingsService, new JsonlTraceStore(root.resolve("runs.jsonl")), null, null,
				null);
		String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE";
		context.bind(new StorageSettings(new StorageSettings.DbSettings(url, "sa", ""),
				new StorageSettings.TraceSettings(StorageSettings.TRACE_JSONL, null, null, null)));
		this.store = new ProcessStore(context);
		this.controller = new AgentsPackController(this.store);
	}

	private static AgentSpec agent(String name) {
		ActionStepSpec step = ActionStepSpec.action(name + "_step", "a step", List.of("UserInput"), name + "_Out",
				"Produce {{userInput}} into the result.");
		GoalStepSpec goalSpec = GoalStepSpec.exportedGoal(name + "_goal", "the goal", name + "_Out");
		DynamicTypeDef type = new DynamicTypeDef(name + "_Out", "an output", null, null, null);
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"), goalSpec, List.of(step), List.of(type));
	}

	@Test
	void listReturnsTheStoredAgentsPack() {
		this.store.saveAgentsPack(new AgentsPack("loan-intake", List.of(agent("alpha"), agent("beta"))));

		List<StoredAgentsPackInfo> listed = this.controller.listAgentsPacks();
		assertThat(listed).hasSize(1);
		assertThat(listed.get(0).name()).isEqualTo("loan-intake");
		assertThat(listed.get(0).agentCount()).isEqualTo(2);
		assertThat(listed.get(0).savedAt()).isNotBlank();
	}

	@Test
	void loadReturnsTheStoredAgentsPack() {
		this.store.saveAgentsPack(new AgentsPack("loan-intake", List.of(agent("alpha"), agent("beta"))));

		StoredAgentsPackResponse response = this.controller.loadAgentsPack("loan-intake");
		assertThat(response.error()).isNull();
		assertThat(response.pack()).isNotNull();
		assertThat(response.pack().process()).isEqualTo("loan-intake");
		assertThat(response.pack().agents()).extracting(AgentSpec::name).containsExactly("alpha", "beta");
	}

	@Test
	void loadOfAnUnknownNameReturnsTheStructuredError() {
		StoredAgentsPackResponse response = this.controller.loadAgentsPack("nope");
		assertThat(response.pack()).isNull();
		assertThat(response.error()).isEqualTo("No saved agents-pack named 'nope'.");
	}

}
