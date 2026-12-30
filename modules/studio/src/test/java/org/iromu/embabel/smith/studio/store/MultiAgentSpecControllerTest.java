/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.iromu.embabel.smith.runtime.trace.JsonlTraceStore;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.studio.storage.StorageContext;
import org.iromu.embabel.smith.studio.storage.StorageNotConfiguredException;
import org.iromu.embabel.smith.studio.storage.StorageSettings;
import org.iromu.embabel.smith.studio.storage.StorageSettingsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Offline tests for the multi-agent-spec store surface: the list and load-by-name
 * endpoints over a real in-memory H2 binding, so the record-to-DTO mapping, the
 * name-to-highest- version resolution, and the structured error are exercised end to end.
 */
class MultiAgentSpecControllerTest {

	@TempDir
	Path root;

	private StorageContext context;

	private ProcessStore store;

	private MultiAgentSpecController controller;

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
		this.controller = new MultiAgentSpecController(this.store);
	}

	private static AgentSpec agent(String name) {
		ActionStepSpec step = ActionStepSpec.action(name + "_step", "a step", List.of("UserInput"), name + "_Out",
				"Produce {{userInput}} into the result.");
		GoalStepSpec goalSpec = GoalStepSpec.exportedGoal(name + "_goal", "the goal", name + "_Out");
		DynamicTypeDef type = new DynamicTypeDef(name + "_Out", "an output", null, null, null);
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"), goalSpec, List.of(step), List.of(type));
	}

	/**
	 * An agent whose only input is one no member produces — disconnected on both checks.
	 */
	private static AgentSpec disconnectedAgent(String name) {
		ActionStepSpec step = ActionStepSpec.action(name + "_step", "a step", List.of("Ghost"), name + "_Out",
				"Produce {{ghost}} into the result.");
		GoalStepSpec goalSpec = GoalStepSpec.exportedGoal(name + "_goal", "the goal", name + "_Out");
		DynamicTypeDef type = new DynamicTypeDef(name + "_Out", "an output", null, null, null);
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"), goalSpec, List.of(step), List.of(type));
	}

	@Test
	void listReturnsTheStoredMultiAgentSpec() {
		this.store.saveMultiAgentSpec(new MultiAgentSpec("loan-intake", List.of(agent("alpha"), agent("beta"))));

		List<StoredMultiAgentSpecInfo> listed = this.controller.listMultiAgentSpecs();
		assertThat(listed).hasSize(1);
		assertThat(listed.get(0).name()).isEqualTo("loan-intake");
		assertThat(listed.get(0).agentCount()).isEqualTo(2);
		assertThat(listed.get(0).savedAt()).isNotBlank();
	}

	@Test
	void loadReturnsTheStoredMultiAgentSpec() {
		this.store.saveMultiAgentSpec(new MultiAgentSpec("loan-intake", List.of(agent("alpha"), agent("beta"))));

		StoredMultiAgentSpecResponse response = this.controller.loadMultiAgentSpec("loan-intake");
		assertThat(response.error()).isNull();
		assertThat(response.spec()).isNotNull();
		assertThat(response.spec().process()).isEqualTo("loan-intake");
		assertThat(response.spec().agents()).extracting(AgentSpec::name).containsExactly("alpha", "beta");
		assertThat(response.warnings()).isEmpty();
	}

	@Test
	void loadReportsTheFindingsOfAnMultiAgentSpecThatDoesNotValidate() {
		this.store.saveMultiAgentSpec(new MultiAgentSpec("broken", List.of(agent("alpha"), disconnectedAgent("beta"))));

		StoredMultiAgentSpecResponse response = this.controller.loadMultiAgentSpec("broken");
		assertThat(response.error()).isNull();
		assertThat(response.spec()).isNotNull();
		assertThat(response.warnings()).isNotEmpty();
		assertThat(String.join("; ", response.warnings())).contains("Ghost").contains("agent 'beta'");
	}

	@Test
	void loadOfAnUnknownNameReturnsTheStructuredError() {
		StoredMultiAgentSpecResponse response = this.controller.loadMultiAgentSpec("nope");
		assertThat(response.spec()).isNull();
		assertThat(response.error()).isEqualTo("No saved multi-agent-spec named 'nope'.");
	}

	@Test
	void saveStoresAValidMultiAgentSpecAndReturnsItsName() {
		MultiAgentSpec spec = new MultiAgentSpec("loan-intake", List.of(agent("alpha"), agent("beta")));

		SaveMultiAgentSpecResponse response = this.controller.saveMultiAgentSpec(new SaveMultiAgentSpecRequest(spec));

		assertThat(response.ok()).isTrue();
		assertThat(response.name()).isEqualTo("loan-intake");
		assertThat(response.error()).isNull();
		// The saved spec is readable back under the name it declares.
		assertThat(this.controller.loadMultiAgentSpec("loan-intake").spec()).isNotNull();
	}

	@Test
	void saveRefusesAnMultiAgentSpecWithABlankProcess() {
		MultiAgentSpec spec = new MultiAgentSpec("   ", List.of(agent("alpha")));

		SaveMultiAgentSpecResponse response = this.controller.saveMultiAgentSpec(new SaveMultiAgentSpecRequest(spec));

		assertThat(response.ok()).isFalse();
		assertThat(response.error()).isEqualTo("No multi-agent-spec to save.");
	}

	@Test
	void saveRefusesAnMultiAgentSpecThatDoesNotValidate() {
		MultiAgentSpec spec = new MultiAgentSpec("broken", List.of(agent("alpha"), disconnectedAgent("beta")));

		SaveMultiAgentSpecResponse response = this.controller.saveMultiAgentSpec(new SaveMultiAgentSpecRequest(spec));

		assertThat(response.ok()).isFalse();
		assertThat(response.error()).contains("not valid").contains("Ghost");
	}

	@Test
	void reportsAStorageFailureAsAStructuredError() {
		ProcessStore failing = mock(ProcessStore.class);
		when(failing.loadMultiAgentSpec("loan-intake")).thenThrow(new StorageNotConfiguredException());

		StoredMultiAgentSpecResponse response = new MultiAgentSpecController(failing).loadMultiAgentSpec("loan-intake");

		assertThat(response.spec()).isNull();
		assertThat(response.error()).contains("Storage not configured");
	}

}
