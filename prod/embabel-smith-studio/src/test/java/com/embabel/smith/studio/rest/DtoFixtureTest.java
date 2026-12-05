/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.rest;

import com.embabel.smith.common.model.ActionStepSpec;
import com.embabel.smith.common.model.AgentSpec;
import com.embabel.smith.common.model.AgentSpecManifest;
import com.embabel.smith.common.model.DynamicTypeDef;
import com.embabel.smith.common.model.GoalStepSpec;
import com.embabel.smith.studio.rest.dto.CostSettingsResponse;
import com.embabel.smith.studio.rest.dto.IterationInfo;
import com.embabel.smith.studio.rest.dto.ModelCatalog;
import com.embabel.smith.studio.rest.dto.PackInfo;
import com.embabel.smith.studio.rest.dto.RunResponse;
import com.embabel.smith.studio.rest.dto.SimulateResponse;
import com.embabel.smith.studio.rest.dto.SkillInfo;
import com.embabel.smith.studio.rest.dto.SourceInfo;
import com.embabel.smith.studio.rest.dto.StatusResponse;
import com.embabel.smith.studio.rest.dto.StepInfo;
import com.embabel.smith.studio.rest.dto.StoredPackInfo;
import com.embabel.smith.studio.rest.dto.StoredPackResponse;
import com.embabel.smith.studio.rest.dto.TraceInfo;
import com.embabel.smith.studio.rest.dto.TrustResponse;
import com.embabel.smith.studio.storage.CostSettings;
import com.embabel.smith.studio.storage.StorageSettings;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/**
 * The backend half of the API contract fixtures: every response the studio frontend
 * consumes is deserialized into the {@code rest/dto} record it came from, and a canonical
 * instance of that record is serialized back and compared with the fixture's field names.
 * A field renamed on either side therefore fails here as well as the frontend's own
 * contract test.
 *
 * <p>
 * The canonical instances mirror the fixture values on purpose -- the comparison is on
 * names, so mirroring keeps the only possible complaint a naming one. The mapper is
 * Jackson's own rather than Spring Boot's, whose default tolerates unknown properties and
 * would let a renamed record component pass.
 */
class DtoFixtureTest {

	private static final String MODEL = "Qwen-instruct";

	private static final ObjectMapper MAPPER = new ObjectMapper()
		.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

	/**
	 * Accessors that are derived rather than record components: Jackson writes them
	 * beside the components, so {@code DbSettings.isConfigured()} reaches the wire as
	 * {@code configured} although no DTO component and no frontend field carries it. The
	 * fixture stays on the component side, because the deserialization direction refuses
	 * a key that is not one.
	 */
	private static final Set<String> DERIVED_ACCESSORS = Set.of("/packDb/configured");

	/**
	 * One fixture, the record it decodes to, and the DTO instance that re-serializes to
	 * its names.
	 */
	private record Case(String file, Class<?> dto, Object canonical, boolean list) {
	}

	private static Stream<Case> contractCases() {
		var prices = prices();
		return Stream.of(new Case("status.json", StatusResponse.class, new StatusResponse(true, MODEL, null), false),
				new Case("models.json", ModelCatalog.class, new ModelCatalog(List.of(MODEL, "Qwen-thinking"), MODEL),
						false),
				new Case("sources.json", SourceInfo.class,
						List.of(new SourceInfo("folder:/srv/embabel/agent-specs", "folder"),
								new SourceInfo("git:https://github.com/embabel/agent-specs.git", "git")),
						true),
				new Case("packs.json", PackInfo.class, List.of(
						new PackInfo("coding", "9f2c1a7d4b8e6f03a5d7c1e9b3f60842cd17ae59f0b26d8e3c4a7f01be95d2c6",
								"CANDIDATE", 0.86, false, "2026-12-03T18:04:12Z"),
						new PackInfo("compose-explain",
								"41ab77c0e5d9f2a80c3f6b9d27e4a18c5db0f7e396a2c4d81f0b7ea5dc83946f", "PUBLISHED", 0.93,
								true, "2026-11-29T07:41:05Z")),
						true),
				new Case("skills.json", SkillInfo.class,
						List.of(new SkillInfo("repo-map", "Where the code lives — locate the files before editing them",
								2),
								new SkillInfo("patch-notes", "How to edit a file without breaking its neighbours", 1)),
						true),
				new Case("stored-packs.json", StoredPackInfo.class,
						List.of(new StoredPackInfo("coding", "change", 3, "2026-12-03T18:04:12Z")), true),
				new Case("stored-pack.coding.json", StoredPackResponse.class, StoredPackResponse.of(codingSpec()),
						false),
				new Case("traces.coding.json", TraceInfo.class, traces(), true),
				new Case("simulate-ok.json", SimulateResponse.class, simulateOk(), false),
				new Case("run-ok.json", RunResponse.class, RunResponse.ok(
						"Goal reached: the change is in the working directory and the repository's own check passed.",
						"r-2026-12-04-1012"), false),
				new Case("run-error.json", RunResponse.class,
						RunResponse.noEndpoint("No model endpoint is configured, so the goal cannot be run."), false),
				new Case("cost-settings-get.json", CostSettings.class, new CostSettings(prices), false),
				new Case("cost-settings-put.json", CostSettingsResponse.class,
						CostSettingsResponse.of(new CostSettings(prices)), false),
				new Case("cost-settings-refusal.json", CostSettingsResponse.class, CostSettingsResponse
					.failed("'gpt-4o-mini' has no non-negative price; the studio kept its previous prices."), false),
				new Case("storage-settings.json", StorageSettings.class, storageSettings(), false),
				new Case("check-trust.json", TrustResponse.class,
						TrustResponse.ok("coding", "standard", false, List.of("network"),
								List.of("file", "math", "network")),
						false),
				new Case("improve-ok.json", IterationInfo.class,
						new IterationInfo(true, 1, List.of(), List.of("coding"), false, null, null), false));
	}

	private static Map<String, Double> prices() {
		var prices = new LinkedHashMap<String, Double>();
		prices.put(MODEL, 0.01);
		prices.put("Qwen-thinking", 0.004);
		return prices;
	}

	private static StorageSettings storageSettings() {
		return new StorageSettings(
				new StorageSettings.DbSettings("jdbc:postgresql://localhost:5433/smith", "smith", null),
				new StorageSettings.TraceSettings(StorageSettings.TRACE_POSTGRES_SAME, null, null, null));
	}

	private static ActionStepSpec step(String name, String description, List<String> inputTypeNames,
			String outputTypeName, String prompt, List<String> toolGroups) {
		return new ActionStepSpec(ActionStepSpec.STEP_TYPE, name, description, inputTypeNames, outputTypeName, prompt,
				null, null, null, null, null, null, toolGroups);
	}

	private static AgentSpec codingSpec() {
		var userRequest = "User request: {{userInput.content}}";
		return new AgentSpec(new AgentSpecManifest("coding", "1.0.0"),
				GoalStepSpec.exportedGoal("change", "The asked-for change has been made in the working directory",
						"ChangeSet"),
				List.of(step("locate", "Find the files the request has to touch, and the tests that cover them",
						List.of("UserInput"), "RepoMap",
						"Locate the paths the request below has to touch. Read before editing, and report paths rather than guesses.\n\n"
								+ userRequest,
						List.of("file")),
						step("patch", "Make the change the request asks for in the working directory",
								List.of("UserInput", "RepoMap"), "ChangeSet",
								"Make the change asked for below in the working directory, starting from the paths located earlier. Change no more than the request asks.\n\n"
										+ userRequest,
								List.of("file")),
						step("check", "Run the working directory's own check once and report what it said",
								List.of("UserInput", "ChangeSet"), "BuildReport",
								"Run the repository's check and report the first failure verbatim.", List.of("shell"))),
				List.of(new DynamicTypeDef("RepoMap", "Where the relevant code lives, as paths", null, null, null),
						new DynamicTypeDef("ChangeSet", "The files touched, with what changed in each", null, null,
								null),
						new DynamicTypeDef("BuildReport", "What the check said, pass or fail", null, null, null)));
	}

	private static SimulateResponse simulateOk() {
		return new SimulateResponse(true,
				"ChangeSet: 2 files touched — cli/ComposeCommand.kt, cli/Options.kt. Check green (41 tests, 0 failures).",
				null, null,
				List.of(new SimulateResponse.Step("locate", "completed", 1875L,
						"3 paths: cli/ComposeCommand.kt, cli/Options.kt, test/ComposeCommandTest.kt"),
						new SimulateResponse.Step("patch", "completed", 4620L,
								"Added the flag and threaded it to the executor; 2 files touched."),
						new SimulateResponse.Step("check", "completed", 10240L,
								"./mvnw -q test: 41 tests, 0 failures")));
	}

	private static TraceInfo trace(String runId, String timestamp, String resolvedAt, String input, String planner,
			String trustTier, List<StepInfo> steps, boolean success, String error, String outputExcerpt) {
		return new TraceInfo(runId, timestamp, "folder:/srv/embabel/agent-specs", "coding", resolvedAt, "coding",
				"change", input, planner, trustTier, steps, success, error, outputExcerpt, MODEL);
	}

	private static List<TraceInfo> traces() {
		return List.of(
				trace("r-2026-12-04-0917", "2026-12-04T09:17:04Z", "2026-12-04T09:16:58Z",
						"Add a --dry-run flag to the compose CLI and keep the tests green.", "GOAP", "standard",
						List.of(new StepInfo("locate", "completed", 2140L,
								"3 paths: cli/ComposeCommand.kt, cli/Options.kt, test/ComposeCommandTest.kt"),
								new StepInfo("patch", "completed", 5320L,
										"Added the flag and threaded it to the executor; 2 files touched."),
								new StepInfo("check", "completed", 11800L, "./mvnw -q test: 41 tests, 0 failures")),
						true, null, "ChangeSet: 2 files, check green"),
				trace("r-2026-12-04-0852", "2026-12-04T08:52:19Z", "2026-12-04T08:52:11Z",
						"Rename ComposePane to BuilderPane across the studio frontend.", "GOAP", "standard",
						List.of(new StepInfo("locate", "completed", 1960L, "6 files reference the component"),
								new StepInfo("patch", "failed", 4410L,
										"Refused: the shell imports the old name and the check would not compile")),
						false, "goal not reached: verify stopped after 2 steps", null),
				trace("r-2026-12-03-1735", "2026-12-03T17:35:41Z", "2026-12-03T17:35:30Z",
						"The compose command broke after the last refactor — find the failing path and fix it.",
						"Hybrid", "restricted",
						List.of(new StepInfo("locate", "completed", 2310L,
								"Failing path runs through ComposePane.onDrop"),
								new StepInfo("patch", "completed", 6050L, "Guarded the empty payload; 1 file touched"),
								new StepInfo("check", "completed", 9870L, "./mvnw -q test: 41 tests, 0 failures")),
						true, null, "ChangeSet: 1 file, check green"));
	}

	@Nested
	class DecodingEachFixtureIntoItsRecord {

		@ParameterizedTest(name = "{0}")
		@MethodSource("com.embabel.smith.studio.rest.DtoFixtureTest#contractCases")
		void decodesWithoutInventingOrDroppingAField(Case fixtureCase) {
			var type = fixtureCase.list()
					? MAPPER.getTypeFactory().constructCollectionType(List.class, fixtureCase.dto())
					: MAPPER.constructType(fixtureCase.dto());
			var decoded = read(fixtureCase.file(), type);
			assertThat(decoded).isNotNull();
		}

	}

	@Nested
	class SerializingACanonicalDto {

		@ParameterizedTest(name = "{0}")
		@MethodSource("com.embabel.smith.studio.rest.DtoFixtureTest#contractCases")
		void writesTheFieldNamesTheFixtureCarries(Case fixtureCase) {
			var written = keyPaths(MAPPER.valueToTree(fixtureCase.canonical()));
			written.removeAll(DERIVED_ACCESSORS);
			assertThat(written).as(fixtureCase.file()).isEqualTo(keyPaths(fixture(fixtureCase.file())));
		}

	}

	@Nested
	class FixtureKeysAgainstTheRecordComponents {

		@ParameterizedTest(name = "{0}")
		@MethodSource("com.embabel.smith.studio.rest.DtoFixtureTest#contractCases")
		void carriesExactlyTheComponentsOfTheRecord(Case fixtureCase) {
			var components = Arrays.stream(fixtureCase.dto().getRecordComponents())
				.map((component) -> component.getName())
				.collect(Collectors.toCollection(TreeSet::new));
			for (JsonNode element : elements(fixture(fixtureCase.file()))) {
				assertThat(namesOf(element)).as(fixtureCase.file()).isEqualTo(components);
			}
		}

	}

	@Nested
	class FixturesWithNoRecordBehindThem {

		@Test
		void goalsIsAListOfGoalNames() {
			var goals = fixture("goals.json");
			assertThat(goals.isArray()).isTrue();
			assertThat(StreamSupport.stream(goals.spliterator(), false).allMatch(JsonNode::isTextual)).isTrue();
			assertThat(goals.size()).isPositive();
		}

		@Test
		void aServerFailureIsTheSpringErrorEnvelope() {
			var envelope = fixture("simulate-500.json");
			assertThat(namesOf(envelope)).containsExactlyInAnyOrder("timestamp", "status", "error", "path");
			assertThat(envelope.path("status").asInt()).isEqualTo(500);
			assertThat(envelope.path("path").asText()).isEqualTo("/api/simulate");
		}

	}

	/**
	 * The fixture directory: the module-relative one, with a system property for a
	 * relocated build.
	 */
	private static Path fixturesDir() {
		var override = System.getProperty("studio.fixtures.dir");
		if (override != null) {
			return Path.of(override);
		}
		for (var candidate : List.of(Path.of("../frontend/test-fixtures/api"), Path.of("frontend/test-fixtures/api"),
				Path.of("test-fixtures/api"))) {
			if (Files.isDirectory(candidate)) {
				return candidate;
			}
		}
		return fail("No fixture directory found from " + Path.of("").toAbsolutePath()
				+ " — pass -Dstudio.fixtures.dir=<frontend/test-fixtures/api>");
	}

	private static JsonNode fixture(String file) {
		try {
			return MAPPER.readTree(Files.readString(fixturesDir().resolve(file)));
		}
		catch (IOException ex) {
			throw new IllegalStateException("Fixture " + file + " could not be read", ex);
		}
	}

	private static <T> T read(String file, JavaType type) {
		try {
			return MAPPER.readValue(Files.readString(fixturesDir().resolve(file)), type);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Fixture " + file + " did not decode", ex);
		}
	}

	/**
	 * Every field name in the tree, with array elements folded together so the two sides
	 * compare.
	 */
	private static SortedSet<String> keyPaths(JsonNode node) {
		var paths = new TreeSet<String>();
		collect(node, "", paths);
		return paths;
	}

	private static void collect(JsonNode node, String path, SortedSet<String> into) {
		if (node.isObject()) {
			node.fieldNames().forEachRemaining((name) -> {
				into.add(path + "/" + name);
				collect(node.get(name), path + "/" + name, into);
			});
		}
		else if (node.isArray()) {
			for (JsonNode element : node) {
				collect(element, path + "[]", into);
			}
		}
	}

	private static List<JsonNode> elements(JsonNode root) {
		var elements = new ArrayList<JsonNode>();
		if (root.isArray()) {
			root.forEach(elements::add);
		}
		else {
			elements.add(root);
		}
		return elements;
	}

	private static SortedSet<String> namesOf(JsonNode object) {
		var names = new TreeSet<String>();
		object.fieldNames().forEachRemaining(names::add);
		return names;
	}

}
