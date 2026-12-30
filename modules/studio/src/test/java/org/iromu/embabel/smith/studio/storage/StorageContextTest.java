/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.storage;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.iromu.embabel.smith.runtime.trace.JsonlTraceStore;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.studio.store.ProcessStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The hot-swap path (change: smith-studio-postgres-storage, task 2.6): bind an in-memory
 * database, write, rebind to a second in-memory database, and assert the new binding
 * serves, the old database is untouched, and the old connection pool is closed.
 */
class StorageContextTest {

	@TempDir
	Path root;

	@Test
	void rebindSwapsToTheNewDatabaseAndClosesTheOldPool() throws Exception {
		StorageContext ctx = newContext();
		ProcessStore store = new ProcessStore(ctx);

		String urlOne = memUrl("one");
		String urlTwo = memUrl("two");

		ctx.bind(settings(urlOne));
		StorageBinding first = ctx.main();
		store.saveAgentSpec(spec("alpha"));
		assertThat(store.listAgentSpecs()).extracting(ProcessStore.AgentSpecRecord::name).containsExactly("alpha");

		ctx.bind(settings(urlTwo));

		// The new binding serves: it starts empty and accepts new specs.
		assertThat(store.listAgentSpecs()).isEmpty();
		store.saveAgentSpec(spec("beta"));
		assertThat(store.listAgentSpecs()).extracting(ProcessStore.AgentSpecRecord::name).containsExactly("beta");

		// The old database is untouched: alpha is still stored there.
		assertThat(specCount(urlOne)).isEqualTo(1);

		// The old connection pool is closed.
		assertThat(first.isPoolClosed()).isTrue();

		ctx.shutdown();
	}

	@Test
	void unboundStoreReportsStorageNotConfigured() {
		StorageContext ctx = newContext();
		ProcessStore store = new ProcessStore(ctx);

		// Lists are empty when unbound.
		assertThat(store.listAgentSpecs()).isEmpty();
		assertThat(store.discoveries()).isEmpty();

		// Mutations and loads report the clear error.
		assertThatThrownBy(() -> store.saveAgentSpec(spec("alpha"))).isInstanceOf(StorageNotConfiguredException.class)
			.hasMessageContaining("Storage not configured");
		assertThatThrownBy(() -> store.loadAgentSpec("alpha")).isInstanceOf(StorageNotConfiguredException.class);
		assertThatThrownBy(() -> store.recordDiscovery("folder", "/docs", 1))
			.isInstanceOf(StorageNotConfiguredException.class);

		ctx.shutdown();
	}

	@Test
	void unreachableEndpointKeepsThePreviousBinding() {
		StorageContext ctx = newContext();
		ProcessStore store = new ProcessStore(ctx);

		String urlOne = memUrl("keep");
		ctx.bind(settings(urlOne));
		store.saveAgentSpec(spec("alpha"));
		StorageBinding first = ctx.main();

		// Rebinding to an unreachable endpoint fails and the previous binding stays in
		// effect.
		assertThatThrownBy(() -> ctx.bind(settings("jdbc:postgresql://127.0.0.1:1/none")))
			.hasMessageContaining("Cannot connect");
		assertThat(ctx.main()).isSameAs(first);
		assertThat(store.listAgentSpecs()).extracting(ProcessStore.AgentSpecRecord::name).containsExactly("alpha");
		assertThat(first.isPoolClosed()).isFalse();

		ctx.shutdown();
	}

	@Test
	void unreachableEndpointAtStartupBindsTheH2Fallback() {
		StorageSettingsService settingsService = new StorageSettingsService(root);
		settingsService.save(settings("jdbc:postgresql://127.0.0.1:1/none"));
		StorageContext ctx = newContext(settingsService);

		ctx.startup();

		ProcessStore store = new ProcessStore(ctx);
		assertThat(ctx.mode()).isEqualTo(StorageMode.FALLBACK_H2);
		assertThat(ctx.fallbackReason()).contains("Cannot connect");
		store.saveAgentSpec(spec("alpha"));
		assertThat(store.listAgentSpecs()).extracting(ProcessStore.AgentSpecRecord::name).containsExactly("alpha");

		ctx.shutdown();
	}

	@Test
	void fallbackDataSurvivesARestart() {
		StorageSettingsService settingsService = new StorageSettingsService(root);
		settingsService.save(settings("jdbc:postgresql://127.0.0.1:1/none"));
		StorageContext first = newContext(settingsService);
		first.startup();
		new ProcessStore(first).saveAgentSpec(spec("alpha"));
		first.shutdown();

		StorageContext second = newContext(settingsService);
		second.startup();

		assertThat(second.mode()).isEqualTo(StorageMode.FALLBACK_H2);
		assertThat(new ProcessStore(second).listAgentSpecs()).extracting(ProcessStore.AgentSpecRecord::name)
			.containsExactly("alpha");

		second.shutdown();
	}

	@Test
	void bindingAnExternalDatabaseClearsTheFallback() {
		StorageSettingsService settingsService = new StorageSettingsService(root);
		settingsService.save(settings("jdbc:postgresql://127.0.0.1:1/none"));
		StorageContext ctx = newContext(settingsService);
		ctx.startup();
		assertThat(ctx.mode()).isEqualTo(StorageMode.FALLBACK_H2);

		ctx.bind(settings(memUrl("external")));

		assertThat(ctx.mode()).isEqualTo(StorageMode.EXTERNAL);
		assertThat(ctx.fallbackReason()).isNull();

		ctx.shutdown();
	}

	@Test
	void migrateToCopiesTheRowsAndRebinds() throws Exception {
		StorageSettingsService settingsService = new StorageSettingsService(root);
		settingsService.save(settings("jdbc:postgresql://127.0.0.1:1/none"));
		StorageContext ctx = newContext(settingsService);
		ctx.startup();
		ProcessStore store = new ProcessStore(ctx);
		store.saveAgentSpec(spec("alpha"));
		store.saveAgentSpecFiles("alpha", Map.of("skills/a/SKILL.md", "the file"));
		store.recordDiscovery("folder", "/docs", 3);

		String target = memUrl("target");
		StorageMigration.MigrationCounts counts = ctx.migrateTo(settings(target));

		assertThat(counts.specs()).isEqualTo(1);
		assertThat(counts.specFiles()).isEqualTo(1);
		assertThat(counts.discoveries()).isEqualTo(1);
		assertThat(ctx.mode()).isEqualTo(StorageMode.EXTERNAL);
		assertThat(ctx.activeUrl()).isEqualTo(target);
		assertThat(store.listAgentSpecs()).extracting(ProcessStore.AgentSpecRecord::name).containsExactly("alpha");
		assertThat(store.loadAgentSpecFiles("alpha")).containsEntry("skills/a/SKILL.md", "the file");
		// The fallback file keeps its copy: the snapshot outlives the migration.
		assertThat(specCount(fallbackUrl())).isEqualTo(1);

		ctx.shutdown();
	}

	@Test
	void migrateWithoutABoundSourceFails() {
		StorageContext ctx = newContext();

		assertThatThrownBy(() -> ctx.migrateTo(settings(memUrl("target"))))
			.isInstanceOf(StorageNotConfiguredException.class);

		ctx.shutdown();
	}

	private StorageContext newContext() {
		return newContext(new StorageSettingsService(root));
	}

	private StorageContext newContext(StorageSettingsService settingsService) {
		return new StorageContext(settingsService, new JsonlTraceStore(root.resolve("runs.jsonl")), null, null, null);
	}

	private static StorageSettings settings(String url) {
		return new StorageSettings(new StorageSettings.DbSettings(url, "sa", ""),
				new StorageSettings.TraceSettings(StorageSettings.TRACE_JSONL, null, null, null));
	}

	private static String memUrl(String tag) {
		return "jdbc:h2:mem:" + tag + "-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE";
	}

	private String fallbackUrl() {
		return "jdbc:h2:" + root.resolve("fallback");
	}

	private static int specCount(String url) throws Exception {
		try (Connection c = DriverManager.getConnection(url, "sa", "");
				Statement st = c.createStatement();
				ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM specs")) {
			rs.next();
			return rs.getInt(1);
		}
	}

	private static AgentSpec spec(String name) {
		ActionStepSpec step = ActionStepSpec.action(name + "_step", "a step", List.of("UserInput"), name + "_Out",
				"Produce {{userInput}} into the result.");
		GoalStepSpec goalSpec = GoalStepSpec.exportedGoal(name + "_goal", "the goal", name + "_Out");
		DynamicTypeDef type = new DynamicTypeDef(name + "_Out", "an output", null, null, null);
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"), goalSpec, List.of(step), List.of(type));
	}

}
