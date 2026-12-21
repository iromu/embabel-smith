/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.copilotkit;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.core.LifecycleSidecar;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The chat's offerings — the goal list and the welcome screen's suggestions — carry the
 * same goals a run would accept, and recover when the source arrives late.
 */
class GoalsControllerTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@TempDir
	Path library;

	@Test
	void aRetiredPackIsNotOfferedWhileAHealthyPackIs() throws Exception {
		writePack(library.resolve("healthy"), "healthy-pack", "healthyPackGoal", null);
		Path retired = writePack(library.resolve("retired"), "retired-pack", "retiredPackGoal", null);
		Files.writeString(retired.resolve(LifecycleSidecar.FILE_NAME), "state: retired\n");

		var offered = offered(controllerOver("folder:" + library, "HIGH"));
		// The control: the filter is not blanket — a healthy pack beside the retired one
		// is
		// offered, so the retired pack's absence is the lifecycle check's doing.
		assertThat(offered).contains("healthyPackGoal").doesNotContain("retiredPackGoal");
	}

	@Test
	void aPackWhoseToolGroupTheTierForbidsIsNotOfferedWhileAnAllowedOneIs() throws Exception {
		writePack(library.resolve("plain"), "plain-pack", "plainPackGoal", null);
		writePack(library.resolve("shell"), "shell-pack", "shellPackGoal", "shell");

		var offered = offered(controllerOver("folder:" + library, "STANDARD"));
		assertThat(offered).contains("plainPackGoal").doesNotContain("shellPackGoal");
	}

	@Test
	void theShippedCatalogIsOfferedWholeUnderTheTierTheModuleBootsWith() throws Exception {
		var offered = offered(controllerOver("folder:../../../agent-specs", "HIGH"));
		assertThat(offered).containsExactlyInAnyOrder("arithmeticAnswered", "cliDone", "domainAnswer",
				"explainerComplete", "explainerDone", "ontologyQuestionAnswered", "topicBriefProduced",
				"topicExtracted");
	}

	@Test
	void theSuggestionsShowThePacksOwnSampleInput() throws Exception {
		var sample = "Add a 'forgot password' link to the login form and point it at /forgot.";
		writePack(library.resolve("brief"), "brief-pack", "topicBriefProduced", null, sample);

		var suggestions = suggestions(controllerOver("folder:" + library, "HIGH"));
		// The sample input is the suggestion whole: shown on the pill and sent on
		// click, the text the engine's Ranker matches to the goal the pack dresses.
		assertThat(suggestions).containsExactly(new GoalsController.GoalSuggestion(sample, sample));
	}

	@Test
	void aPackThatDeclaresNoSampleInputFallsBackToItsDressedNameAndDescription() throws Exception {
		writePack(library.resolve("brief"), "brief-pack", "topicBriefProduced", null, null);
		Path retired = writePack(library.resolve("retired"), "retired-pack", "retiredPackGoal", null);
		Files.writeString(retired.resolve(LifecycleSidecar.FILE_NAME), "state: retired\n");

		var suggestions = suggestions(controllerOver("folder:" + library, "HIGH"));
		// The fallback dressing: the identifier reads as a pill label, and the message
		// is the goal's own description. The retired pack is absent here exactly as it
		// is from the goal list.
		assertThat(suggestions).containsExactly(
				new GoalsController.GoalSuggestion("Topic Brief Produced", "A goal the offering test reads"));
	}

	@Test
	void anUnreadableSourceRaisesNamingItAndTheEndpointRecoversWhenTheSourceArrives() throws Exception {
		var late = library.resolve("late");
		var mvc = controllerOver("folder:" + late, "HIGH");
		// The first read raises, and the raise must not wedge the endpoint: only a
		// successful
		// read is cached.
		var thrown = catchThrowable(() -> mvc.perform(get("/api/goals")));
		assertThat(thrown).isNotNull();
		writePack(late.resolve("late-pack"), "late-pack", "latePackGoal", null);
		assertThat(offered(mvc)).containsExactly("latePackGoal");
	}

	private static MockMvc controllerOver(String sourceUri, String tier) {
		return MockMvcBuilders
			.standaloneSetup(
					new GoalsController(new EmbabelSmithProperties(List.of(sourceUri), tier, null, null, null)))
			.build();
	}

	private static List<String> offered(MockMvc mvc) throws Exception {
		var body = mvc.perform(get("/api/goals"))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		var names = new ArrayList<String>();
		MAPPER.readTree(body).forEach((node) -> names.add(node.asText()));
		return names;
	}

	private static List<GoalsController.GoalSuggestion> suggestions(MockMvc mvc) throws Exception {
		var body = mvc.perform(get("/api/suggestions"))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		var suggestions = new ArrayList<GoalsController.GoalSuggestion>();
		MAPPER.readTree(body)
			.forEach((node) -> suggestions
				.add(new GoalsController.GoalSuggestion(node.get("title").asText(), node.get("message").asText())));
		return suggestions;
	}

	// A pack in the shape the runtime's own test packs carry: manifest, goal, one action
	// step over UserInput. The tool group is optional — null declares none — and so is
	// the sample input.
	private static Path writePack(Path pack, String name, String goal, String toolGroup) throws IOException {
		return writePack(pack, name, goal, toolGroup, null);
	}

	private static Path writePack(Path pack, String name, String goal, String toolGroup, String sampleInput)
			throws IOException {
		Files.createDirectories(pack.resolve("steps"));
		// The validator requires the types/ directory to exist even when it stays empty —
		// a
		// pack without it is refused before its steps are ever read.
		Files.createDirectories(pack.resolve("types"));
		var sample = (sampleInput != null) ? "sampleInput: \"" + sampleInput + "\"\n" : "";
		Files.writeString(pack.resolve("manifest.yml"), "name: " + name + "\nversion: 1.0.0\n" + sample);
		Files.writeString(pack.resolve("goal.yml"), """
				stepType: goal
				name: %s
				description: "A goal the offering test reads"
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				export: true
				""".formatted(goal));
		var groups = (toolGroup == null) ? "" : "toolGroups:\n  - " + toolGroup + "\n";
		// The prompt interpolates the declared input: a step whose prompt never names its
		// input is refused by the validator, and a refused pack is no pack at all.
		Files.writeString(pack.resolve("steps/do.yml"), """
				stepType: action
				name: do
				description: "A step the offering test reads"
				inputTypeNames:
				  - UserInput
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				""" + groups + """
				prompt: |
				  Do the thing the user asked for.
				  User request: {{userInput.content}}
				""");
		return pack;
	}

}
