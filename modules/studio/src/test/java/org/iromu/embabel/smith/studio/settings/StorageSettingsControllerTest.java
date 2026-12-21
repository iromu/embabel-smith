/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.settings;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.iromu.embabel.smith.runtime.trace.JsonlTraceStore;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.studio.store.ProcessStore;
import org.iromu.embabel.smith.studio.storage.StorageContext;
import org.iromu.embabel.smith.studio.storage.StorageMode;
import org.iromu.embabel.smith.studio.storage.StorageSettings;
import org.iromu.embabel.smith.studio.storage.StorageSettingsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests for the storage status and migration surface: the status reports what the
 * context is bound to, and a migration copies the bound database into the target, rebinds
 * to it and persists it — while a refused migration leaves the previous state.
 */
class StorageSettingsControllerTest {

	@TempDir
	Path root;

	private StorageSettingsService settingsService;

	private StorageContext context;

	private StorageSettingsController controller;

	@BeforeEach
	void setUp() {
		this.settingsService = new StorageSettingsService(root);
		this.context = new StorageContext(settingsService, new JsonlTraceStore(root.resolve("runs.jsonl")), null, null,
				null);
		this.controller = new StorageSettingsController(context, settingsService);
	}

	@AfterEach
	void tearDown() {
		context.shutdown();
	}

	@Nested
	class Status {

		@Test
		void reportsUnboundWhenNothingIsBound() {
			StorageStatusResponse status = controller.getStatus();
			assertThat(status.mode()).isEqualTo("unbound");
			assertThat(status.endpoint()).isNull();
			assertThat(status.error()).isNull();
		}

		@Test
		void reportsTheBoundEndpoint() {
			String url = memUrl("status");
			context.bind(settings(url));

			StorageStatusResponse status = controller.getStatus();
			assertThat(status.mode()).isEqualTo("external");
			assertThat(status.endpoint()).isEqualTo(url);
		}

	}

	@Nested
	class Migrating {

		@Test
		void copiesTheDataAndPersistsTheTarget() {
			String source = memUrl("source");
			String target = memUrl("target");
			context.bind(settings(source));
			new ProcessStore(context).savePack(pack("alpha"));

			StorageMigrateResponse response = controller.migrate(new StorageMigrateRequest(target, "sa", ""));

			assertThat(response.ok()).isTrue();
			assertThat(response.message()).contains("1 packs");
			assertThat(context.mode()).isEqualTo(StorageMode.EXTERNAL);
			assertThat(context.activeUrl()).isEqualTo(target);
			assertThat(settingsService.load().packDb().url()).isEqualTo(target);
			assertThat(new ProcessStore(context).listPacks()).extracting(ProcessStore.PackRecord::name)
				.containsExactly("alpha");
		}

		@Test
		void refusesABlankEndpoint() {
			String source = memUrl("source");
			context.bind(settings(source));

			StorageMigrateResponse response = controller.migrate(new StorageMigrateRequest(" ", "sa", ""));

			assertThat(response.ok()).isFalse();
			assertThat(response.error()).contains("A target JDBC endpoint is required");
			assertThat(context.activeUrl()).isEqualTo(source);
		}

		@Test
		void refusesWhenNothingIsBound() {
			StorageMigrateResponse response = controller.migrate(new StorageMigrateRequest(memUrl("target"), "sa", ""));

			assertThat(response.ok()).isFalse();
			assertThat(response.error()).contains("Storage not configured");
		}

		@Test
		void keepsThePreviousBindingWhenTheTargetIsUnreachable() {
			String source = memUrl("source");
			context.bind(settings(source));

			StorageMigrateResponse response = controller
				.migrate(new StorageMigrateRequest("jdbc:postgresql://127.0.0.1:1/none", "sa", ""));

			assertThat(response.ok()).isFalse();
			assertThat(response.error()).contains("Cannot connect");
			assertThat(context.activeUrl()).isEqualTo(source);
			assertThat(new ProcessStore(context).listPacks()).isEmpty();
		}

	}

	private static StorageSettings settings(String url) {
		return new StorageSettings(new StorageSettings.DbSettings(url, "sa", ""),
				new StorageSettings.TraceSettings(StorageSettings.TRACE_JSONL, null, null, null));
	}

	private static String memUrl(String tag) {
		return "jdbc:h2:mem:" + tag + "-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE";
	}

	private static AgentSpec pack(String name) {
		ActionStepSpec step = ActionStepSpec.action(name + "_step", "a step", List.of("UserInput"), name + "_Out",
				"Produce {{userInput}} into the result.");
		GoalStepSpec goalSpec = GoalStepSpec.exportedGoal(name + "_goal", "the goal", name + "_Out");
		DynamicTypeDef type = new DynamicTypeDef(name + "_Out", "an output", null, null, null);
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"), goalSpec, List.of(step), List.of(type));
	}

}
