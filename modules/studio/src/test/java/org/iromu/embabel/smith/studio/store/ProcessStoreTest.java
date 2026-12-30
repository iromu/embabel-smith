/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.iromu.embabel.smith.runtime.trace.JsonlTraceStore;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecEntry;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.ReferenceSpec;
import org.iromu.embabel.smith.studio.storage.StorageContext;
import org.iromu.embabel.smith.studio.storage.StorageSettings;
import org.iromu.embabel.smith.studio.storage.StorageSettingsService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests for the database-backed store (change: smith-studio-postgres-storage): a
 * save → list → load round-trip, multiple specs, and the discovery history, against an
 * in-memory H2 binding. The versioning tests are change: publish-keeps-versions — the
 * store keys specs by {@code (name, version)}, so a republish keeps the version it
 * replaces.
 */
class ProcessStoreTest {

	@TempDir
	Path root;

	private StorageContext context;

	private String url;

	@AfterEach
	void cleanup() {
		if (context != null) {
			context.shutdown();
		}
	}

	/** A store bound to a fresh in-memory H2 database. */
	private ProcessStore boundStore() {
		StorageSettingsService settingsService = new StorageSettingsService(root);
		context = new StorageContext(settingsService, new JsonlTraceStore(root.resolve("runs.jsonl")), null, null,
				null);
		url = "jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE";
		context.bind(new StorageSettings(new StorageSettings.DbSettings(url, "sa", ""),
				new StorageSettings.TraceSettings(StorageSettings.TRACE_JSONL, null, null, null)));
		return new ProcessStore(context);
	}

	private AgentSpec spec(String name, String goal) {
		return spec(name, goal, "1.0.0");
	}

	private AgentSpec spec(String name, String goal, String version) {
		ActionStepSpec step = ActionStepSpec.action(name + "_step", "a step", List.of("UserInput"), name + "_Out",
				"Produce {{userInput}} into the result.");
		GoalStepSpec goalSpec = GoalStepSpec.exportedGoal(goal, "the goal", name + "_Out");
		DynamicTypeDef type = new DynamicTypeDef(name + "_Out", "an output", null, null, null);
		return new AgentSpec(new AgentSpecManifest(name, version), goalSpec, List.of(step), List.of(type));
	}

	private AgentSpec specWithPlanner(String name, String goal, String planner) {
		ActionStepSpec step = ActionStepSpec.action(name + "_step", "a step", List.of("UserInput"), name + "_Out",
				"Produce {{userInput}} into the result.");
		GoalStepSpec goalSpec = GoalStepSpec.exportedGoal(goal, "the goal", name + "_Out");
		DynamicTypeDef type = new DynamicTypeDef(name + "_Out", "an output", null, null, null);
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0", planner, null, null), goalSpec, List.of(step),
				List.of(type));
	}

	@Test
	void saveListLoadRoundTripsASpec() {
		ProcessStore store = boundStore();
		AgentSpec original = spec("alpha", "alpha_goal");

		ProcessStore.AgentSpecRecord record = store.saveAgentSpec(original);
		assertThat(record.name()).isEqualTo("alpha");
		assertThat(record.goal()).isEqualTo("alpha_goal");
		assertThat(record.steps()).isEqualTo(1);

		AgentSpec loaded = store.loadAgentSpec("alpha");
		assertThat(loaded).isNotNull();
		assertThat(loaded.name()).isEqualTo("alpha");
		assertThat(loaded.version()).isEqualTo("1.0.0");
		assertThat(loaded.goal().name()).isEqualTo("alpha_goal");
		assertThat(loaded.goal().outputTypeName()).isEqualTo("alpha_Out");
		assertThat(loaded.steps()).hasSize(1);
		assertThat(loaded.step("alpha_step").prompt()).isEqualTo(original.step("alpha_step").prompt());
	}

	@Test
	void aDeclaredPlannerSurvivesTheSaveLoadRoundTrip() {
		ProcessStore store = boundStore();
		store.saveAgentSpec(specWithPlanner("alpha", "alpha_goal", "GOAP"));

		AgentSpec loaded = store.loadAgentSpec("alpha");
		assertThat(loaded.manifest().defaultPlanner()).isEqualTo("GOAP");
	}

	@Test
	void listReflectsMultipleSpecs() {
		ProcessStore store = boundStore();
		store.saveAgentSpec(spec("alpha", "alpha_goal"));
		store.saveAgentSpec(spec("beta", "beta_goal"));

		List<ProcessStore.AgentSpecRecord> records = store.listAgentSpecs();
		assertThat(records).hasSize(2);
		assertThat(records).extracting(ProcessStore.AgentSpecRecord::name).contains("alpha", "beta");
	}

	@Test
	void loadAgentSpecReturnsNullForAnUnknownName() {
		ProcessStore store = boundStore();
		assertThat(store.loadAgentSpec("nope")).isNull();
	}

	@Test
	void loadAgentSpecResolvesTheRawNameTheSavePathSanitized() {
		ProcessStore store = boundStore();
		store.saveAgentSpec(spec("loan intake", "loan_goal"));

		// The save path stores the sanitized name; the load path resolves the raw name
		// the same way, so the endpoints over one resource agree on name semantics.
		assertThat(store.loadAgentSpec("loan intake")).isNotNull();
		assertThat(store.loadAgentSpec("loan_intake")).isNotNull();
	}

	@Test
	void twoVersionsOfOneNameAreStoredAsTwoRows() throws Exception {
		ProcessStore store = boundStore();
		store.saveAgentSpec(spec("alpha", "alpha_goal", "1.0.0"));
		store.saveAgentSpec(spec("alpha", "alpha_v2_goal", "1.1.0"));

		// Two rows, both readable. Keyed by name alone — the mapping before this change —
		// the second save is an update of the one row, so this is 1 row and the 1.0.0
		// content is gone.
		assertThat(versionsOf("alpha")).containsExactlyInAnyOrder("1.0.0", "1.1.0");

		// A bare name resolves to the highest version.
		AgentSpec loaded = store.loadAgentSpec("alpha");
		assertThat(loaded.version()).isEqualTo("1.1.0");
		assertThat(loaded.goal().name()).isEqualTo("alpha_v2_goal");

		// The listing shows the name once, not once per version.
		assertThat(store.listAgentSpecs()).extracting(ProcessStore.AgentSpecRecord::name).containsExactly("alpha");
	}

	@Test
	void republishOfTheSameVersionUpdatesThatRow() throws Exception {
		ProcessStore store = boundStore();
		store.saveAgentSpec(spec("alpha", "alpha_goal", "1.0.0"));
		store.saveAgentSpec(spec("alpha", "alpha_improved_goal", "1.0.0"));

		assertThat(versionsOf("alpha")).containsExactly("1.0.0");
		assertThat(store.loadAgentSpec("alpha").goal().name()).isEqualTo("alpha_improved_goal");

		// A new version of the same name adds a row instead of replacing anything.
		store.saveAgentSpec(spec("alpha", "alpha_next_goal", "1.1.0"));
		assertThat(versionsOf("alpha")).containsExactlyInAnyOrder("1.0.0", "1.1.0");
		assertThat(store.loadAgentSpec("alpha").goal().name()).isEqualTo("alpha_next_goal");
	}

	@Test
	void highestVersionComparesNumericallyNotLexically() throws Exception {
		ProcessStore store = boundStore();
		// The higher version is saved first, so this also fails for an implementation
		// that simply keeps the most recently saved row, and lexicographic order would
		// rank the
		// 1.9.0 above the 1.10.0.
		store.saveAgentSpec(spec("alpha", "alpha_release_goal", "1.10.0"));
		store.saveAgentSpec(spec("alpha", "alpha_older_goal", "1.9.0"));

		assertThat(store.loadAgentSpec("alpha").version()).isEqualTo("1.10.0");
		assertThat(store.listAgentSpecs()).extracting(ProcessStore.AgentSpecRecord::goal)
			.containsExactly("alpha_release_goal");
	}

	@Test
	void specDeclaringNoVersionIsStoredAtTheDefault() throws Exception {
		ProcessStore store = boundStore();
		store.saveAgentSpec(spec("gamma", "gamma_goal", null));

		assertThat(versionsOf("gamma")).containsExactly("1.0.0");
		assertThat(store.loadAgentSpec("gamma")).isNotNull();
	}

	@Test
	void discoveryHistoryAppendsAndReturnsMostRecentFirst() {
		ProcessStore store = boundStore();
		store.recordDiscovery("folder", "/docs/a", 3);
		store.recordDiscovery("git", "https://x/repo", 7);

		List<ProcessStore.DiscoveryRecord> history = store.discoveries();
		assertThat(history).hasSize(2);
		assertThat(history.get(0).location()).isEqualTo("https://x/repo");
		assertThat(history.get(0).docCount()).isEqualTo(7);
		assertThat(history.get(1).location()).isEqualTo("/docs/a");
		assertThat(history.get(1).docCount()).isEqualTo(3);
	}

	@Test
	void emptyStoreListsNoSpecsAndNoDiscoveries() {
		ProcessStore store = boundStore();
		assertThat(store.listAgentSpecs()).isEmpty();
		assertThat(store.listMultiAgentSpecs()).isEmpty();
		assertThat(store.listSpecs()).isEmpty();
		assertThat(store.discoveries()).isEmpty();
	}

	private MultiAgentSpec multiAgentSpec(String process, String version, AgentSpec... agents) {
		List<AgentSpecEntry> memberNames = new ArrayList<>();
		for (AgentSpec agent : agents) {
			memberNames.add(AgentSpecEntry.of(agent.name()));
		}
		return new MultiAgentSpec(new MultiAgentSpecManifest(process, version, memberNames), List.of(agents));
	}

	@Test
	void saveMultiAgentSpecRoundTripsWithAgentOrder() {
		ProcessStore store = boundStore();
		MultiAgentSpec original = multiAgentSpec("loan-intake", "1.0.0", spec("alpha", "alpha_goal"),
				spec("beta", "beta_goal"), spec("gamma", "gamma_goal"));

		store.saveMultiAgentSpec(original);

		MultiAgentSpec loaded = store.loadMultiAgentSpec("loan-intake");
		assertThat(loaded).isNotNull();
		assertThat(loaded.process()).isEqualTo("loan-intake");
		assertThat(loaded.version()).isEqualTo("1.0.0");
		assertThat(loaded.agents()).extracting(AgentSpec::name).containsExactly("alpha", "beta", "gamma");
		assertThat(loaded.agents().get(1).step("beta_step").prompt())
			.isEqualTo(original.agents().get(1).step("beta_step").prompt());
	}

	@Test
	void aMemberAgentsDeclaredPlannerSurvivesTheRoundTrip() {
		ProcessStore store = boundStore();
		store.saveMultiAgentSpec(multiAgentSpec("loan-intake", "1.0.0",
				specWithPlanner("alpha", "alpha_goal", "UTILITY"), spec("beta", "beta_goal")));

		MultiAgentSpec loaded = store.loadMultiAgentSpec("loan-intake");
		assertThat(loaded.agents().get(0).manifest().defaultPlanner()).isEqualTo("UTILITY");
		// The member that declared no planner stays without one.
		assertThat(loaded.agents().get(1).manifest().defaultPlanner()).isNull();
	}

	@Test
	void listMultiAgentSpecsReportsTheAgentCount() {
		ProcessStore store = boundStore();
		store.saveMultiAgentSpec(
				multiAgentSpec("loan-intake", "1.0.0", spec("alpha", "alpha_goal"), spec("beta", "beta_goal")));

		List<ProcessStore.MultiAgentSpecRecord> records = store.listMultiAgentSpecs();
		assertThat(records).hasSize(1);
		assertThat(records.get(0).name()).isEqualTo("loan-intake");
		assertThat(records.get(0).agentCount()).isEqualTo(2);
		assertThat(records.get(0).savedAt()).isNotBlank();
	}

	@Test
	void listSpecsShowsBothKindsWithGoalStepsAgentsAndSkills() {
		ProcessStore store = boundStore();
		store.saveAgentSpec(specWithSkills("alpha", "alpha_goal", "repo-map"));
		store.saveMultiAgentSpec(
				multiAgentSpec("loan-intake", "1.0.0", spec("beta", "beta_goal"), spec("gamma", "gamma_goal")));

		List<StoredSpecInfo> specs = store.listSpecs();
		assertThat(specs).extracting(StoredSpecInfo::name).containsExactlyInAnyOrder("alpha", "loan-intake");

		StoredSpecInfo alpha = specNamed(specs, "alpha");
		assertThat(alpha.kind()).isEqualTo("spec");
		assertThat(alpha.goal()).isEqualTo("alpha_goal");
		assertThat(alpha.steps()).isEqualTo(1);
		assertThat(alpha.agents()).isEqualTo(1);
		assertThat(alpha.skills()).isEqualTo(1);

		StoredSpecInfo intake = specNamed(specs, "loan-intake");
		assertThat(intake.kind()).isEqualTo("multi-agent-spec");
		assertThat(intake.agents()).isEqualTo(2);
		assertThat(intake.steps()).isEqualTo(2);
		// A multi-agent specification aims where its last agent aims.
		assertThat(intake.goal()).isEqualTo("gamma_goal");
		assertThat(intake.skills()).isZero();
	}

	@Test
	void listSpecsCountsEachSkillOnce() {
		ProcessStore store = boundStore();
		store.saveAgentSpec(specWithSkills("alpha", "alpha_goal", "repo-map", "repo-map", "patch-notes"));

		assertThat(specNamed(store.listSpecs(), "alpha").skills()).isEqualTo(2);
	}

	/** An agent spec whose steps reference the given skills, one step per skill name. */
	private AgentSpec specWithSkills(String name, String goal, String... skills) {
		List<ActionStepSpec> steps = new ArrayList<>();
		for (String skill : skills) {
			steps.add(new ActionStepSpec(ActionStepSpec.STEP_TYPE, name + "_step_" + skill, "a step",
					List.of("UserInput"), name + "_Out", "Produce {{userInput}}.", null, null, null, null, null, null,
					null, List.of(ReferenceSpec.of(skill))));
		}
		GoalStepSpec goalSpec = GoalStepSpec.exportedGoal(goal, "the goal", name + "_Out");
		DynamicTypeDef type = new DynamicTypeDef(name + "_Out", "an output", null, null, null);
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"), goalSpec, steps, List.of(type));
	}

	private static StoredSpecInfo specNamed(List<StoredSpecInfo> specs, String name) {
		return specs.stream().filter((s) -> s.name().equals(name)).findFirst().orElseThrow();
	}

	@Test
	void highestVersionOfAnMultiAgentSpecNameWins() {
		ProcessStore store = boundStore();
		// The higher version is saved first, so this also fails for an implementation
		// that keeps the most recently saved row, and lexicographic order would rank
		// the 1.9.0 above the 1.10.0.
		store.saveMultiAgentSpec(multiAgentSpec("loan-intake", "1.10.0", spec("alpha", "alpha_goal")));
		store.saveMultiAgentSpec(multiAgentSpec("loan-intake", "1.9.0", spec("beta", "beta_goal")));

		MultiAgentSpec loaded = store.loadMultiAgentSpec("loan-intake");
		assertThat(loaded.version()).isEqualTo("1.10.0");
		assertThat(loaded.agents()).extracting(AgentSpec::name).containsExactly("alpha");
		assertThat(store.listMultiAgentSpecs()).extracting(ProcessStore.MultiAgentSpecRecord::agentCount)
			.containsExactly(1);
	}

	@Test
	void loadMultiAgentSpecReturnsNullForAnUnknownName() {
		ProcessStore store = boundStore();
		assertThat(store.loadMultiAgentSpec("nope")).isNull();
	}

	@Test
	void multiAgentSpecDeclaringNoVersionIsStoredAtTheDefault() {
		ProcessStore store = boundStore();
		store.saveMultiAgentSpec(multiAgentSpec("gamma", "", spec("alpha", "alpha_goal")));

		assertThat(store.loadMultiAgentSpec("gamma")).isNotNull();
	}

	@Test
	void multiAgentSpecNameIsSanitized() {
		ProcessStore store = boundStore();
		store.saveMultiAgentSpec(multiAgentSpec("loan intake!", "1.0.0", spec("alpha", "alpha_goal")));

		assertThat(store.loadMultiAgentSpec("loan_intake_")).isNotNull();
		assertThat(store.listMultiAgentSpecs()).extracting(ProcessStore.MultiAgentSpecRecord::name)
			.containsExactly("loan_intake_");
	}

	@Test
	void loadMultiAgentSpecResolvesTheRawNameTheSavePathSanitized() {
		ProcessStore store = boundStore();
		store.saveMultiAgentSpec(multiAgentSpec("loan intake!", "1.0.0", spec("alpha", "alpha_goal")));

		assertThat(store.loadMultiAgentSpec("loan intake!")).isNotNull();
		assertThat(store.loadMultiAgentSpec("loan_intake_")).isNotNull();
	}

	@Test
	void saveAgentSpecFilesStoresAndLoadsThemPathOrdered() {
		ProcessStore store = boundStore();
		Map<String, String> files = new LinkedHashMap<>();
		files.put("skills/b/SKILL.md", "# B");
		files.put("skills/a/SKILL.md", "# A");
		files.put("skills/a/scripts/run.js", "export default 1");

		store.saveAgentSpecFiles("alpha", files);

		Map<String, String> loaded = store.loadAgentSpecFiles("alpha");
		assertThat(loaded).containsOnlyKeys("skills/b/SKILL.md", "skills/a/SKILL.md", "skills/a/scripts/run.js");
		// A path-ordered listing is stable regardless of insertion order.
		assertThat(List.copyOf(loaded.keySet())).containsExactly("skills/a/SKILL.md", "skills/a/scripts/run.js",
				"skills/b/SKILL.md");
		assertThat(loaded.get("skills/a/scripts/run.js")).isEqualTo("export default 1");
	}

	@Test
	void saveAgentSpecFilesReplacesThePreviousSet() {
		ProcessStore store = boundStore();
		store.saveAgentSpecFiles("alpha", Map.of("skills/old/SKILL.md", "# Old"));

		// A re-import is the source of truth: the new set replaces the old, and an empty
		// capture clears what was there rather than merging into it.
		store.saveAgentSpecFiles("alpha", Map.of("skills/new/SKILL.md", "# New"));
		assertThat(store.loadAgentSpecFiles("alpha")).containsOnlyKeys("skills/new/SKILL.md");

		store.saveAgentSpecFiles("alpha", Map.of());
		assertThat(store.loadAgentSpecFiles("alpha")).isEmpty();
	}

	@Test
	void aReImportWithOverlappingPathsReplacesTheStoredContent() {
		ProcessStore store = boundStore();
		store.saveAgentSpecFiles("alpha",
				Map.of("skills/repo-map/SKILL.md", "# First", "skills/repo-map/scripts/lookup.js", "v1"));

		// A re-import recaptures the same paths — overlapping keys are the normal case,
		// not an edge.
		store.saveAgentSpecFiles("alpha", Map.of("skills/repo-map/SKILL.md", "# Second"));

		Map<String, String> loaded = store.loadAgentSpecFiles("alpha");
		assertThat(loaded).containsOnlyKeys("skills/repo-map/SKILL.md");
		assertThat(loaded.get("skills/repo-map/SKILL.md")).isEqualTo("# Second");
	}

	@Test
	void saveAgentSpecFileUpsertsASingleFileWithoutTouchingTheRest() {
		ProcessStore store = boundStore();
		store.saveAgentSpecFiles("alpha",
				Map.of("skills/repo-map/SKILL.md", "# First", "skills/repo-map/scripts/lookup.js", "keep me"));

		store.saveAgentSpecFile("alpha", "skills/repo-map/SKILL.md", "# Edited");
		assertThat(store.loadAgentSpecFiles("alpha").get("skills/repo-map/SKILL.md")).isEqualTo("# Edited");
		assertThat(store.loadAgentSpecFiles("alpha").get("skills/repo-map/scripts/lookup.js")).isEqualTo("keep me");

		// A path that was not stored before is added, not rejected.
		store.saveAgentSpecFile("alpha", "skills/repo-map/NOTES.md", "# Notes");
		assertThat(store.loadAgentSpecFiles("alpha")).containsKey("skills/repo-map/NOTES.md");
	}

	@Test
	void loadAgentSpecFilesIsEmptyForASpecWithNone() {
		ProcessStore store = boundStore();
		assertThat(store.loadAgentSpecFiles("no-such-spec")).isEmpty();
	}

	/** The versions stored for one spec name, read straight off the table. */
	private List<String> versionsOf(String name) throws Exception {
		List<String> versions = new ArrayList<>();
		try (Connection connection = DriverManager.getConnection(url, "sa", "");
				Statement statement = connection.createStatement();
				ResultSet rows = statement.executeQuery("SELECT version FROM specs WHERE name = '" + name + "'")) {
			while (rows.next()) {
				versions.add(rows.getString(1));
			}
		}
		return versions;
	}

}
