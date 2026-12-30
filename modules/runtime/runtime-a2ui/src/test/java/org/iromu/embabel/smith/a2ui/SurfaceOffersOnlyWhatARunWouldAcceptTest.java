/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.core.LifecycleSidecar;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The raise for an unreadable source is not remembered: a source that arrives later must
 * still be offered.
 */
class SurfaceOffersOnlyWhatARunWouldAcceptTest {

	@TempDir
	Path library;

	@Test
	void aRetiredSpecIsNotOfferedWhileAHealthySpecIs() throws Exception {
		writeSpec(library.resolve("healthy"), "healthy-spec", "healthySpecGoal", null);
		Path retired = writeSpec(library.resolve("retired"), "retired-spec", "retiredSpecGoal", null);
		Files.writeString(retired.resolve(LifecycleSidecar.FILE_NAME), "state: retired\n");

		var offered = offered("folder:" + library, "HIGH");
		// The control: the filter is not blanket — a healthy spec beside the retired
		// one is offered, so the retired spec's absence is the lifecycle check's doing.
		assertThat(offered).contains("healthySpecGoal").doesNotContain("retiredSpecGoal");
	}

	@Test
	void aSpecWhoseToolGroupTheTierForbidsIsNotOfferedWhileAnAllowedOneIs() throws Exception {
		writeSpec(library.resolve("plain"), "plain-spec", "plainSpecGoal", null);
		// The combination the module's own refusal states already demonstrate: the
		// shell tool group under STANDARD, the shell-runner spec's shape.
		writeSpec(library.resolve("shell"), "shell-spec", "shellSpecGoal", "shell");

		var offered = offered("folder:" + library, "STANDARD");
		assertThat(offered).contains("plainSpecGoal").doesNotContain("shellSpecGoal");
	}

	@Test
	void thePlainSourceIsOfferedWholeUnderTheTierTheModuleBootsWith() throws Exception {
		// The catalog the module runs by default: the nine flat specs, whose goals are
		// the whole exported set under HIGH — the tier allows every tool group, so
		// arithmetic's math and shell-runner's shell travel with the rest. The catalog's
		// folders of definitions (coding-agent/, skill-first-agent/) are not flat specs,
		// and a folder source passes them by without a word.
		var offered = offered("folder:../../../agent-specs", "HIGH");
		assertThat(offered).containsExactlyInAnyOrder("arithmeticAnswered", "cliDone", "domainAnswer",
				"explainerComplete", "explainerDone", "guardedSummaryProduced", "ontologyQuestionAnswered",
				"topicBriefProduced", "topicExtracted");
	}

	@Test
	void anUnreadableSourceRaisesNamingIt() {
		var missing = library.resolve("not-yet");
		var skills = new A2uiSourceSkills("folder:" + missing, TrustTier.HIGH);
		var thrown = catchThrowable(skills::skills);
		assertThat(thrown).as("the unreadable source raises, naming it").isInstanceOf(IllegalStateException.class);
		assertThat(thrown).hasMessageContaining("folder:" + missing);
	}

	@Test
	void aFailureIsNotCachedSoTheEndpointRecoversWhenTheSourceArrives() throws Exception {
		var late = library.resolve("late");
		var skills = new A2uiSourceSkills("folder:" + late, TrustTier.HIGH);
		// The first read raises, and the raise must not wedge the reader: only a
		// successful read is cached.
		assertThat(catchThrowable(skills::skills)).isNotNull();
		writeSpec(late.resolve("late-spec"), "late-spec", "lateSpecGoal", null);
		assertThat(namesOf(skills)).containsExactly("lateSpecGoal");
	}

	@Test
	void statusReportsAnUnreadableSourceWithoutRaising() throws Exception {
		var missing = library.resolve("not-yet");
		var mvc = controllerOver("folder:" + missing, "HIGH");
		var body = mvc.perform(get("/api/status"))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		// The control the card cannot give: the same unreadable source that raises in
		// the skill list is named here, as data rather than as a failure.
		assertThat(body).contains("\"source\":\"folder:" + missing + "\"").contains("\"sourceReadable\":false");
	}

	@Test
	void statusReportsAReadableSourceAsSuch() throws Exception {
		writeSpec(library.resolve("healthy"), "healthy-spec", "healthySpecGoal", null);
		var body = controllerOver("folder:" + library, "HIGH").perform(get("/api/status"))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(body).contains("\"status\":\"UP\"").contains("\"sourceReadable\":true");
	}

	private static MockMvc controllerOver(String sourceUri, String tier) {
		var skills = new A2uiSourceSkills(sourceUri, TrustTier.valueOf(tier.toUpperCase(Locale.ROOT)));
		return MockMvcBuilders
			.standaloneSetup(
					new A2uiController(skills, new EmbabelSmithProperties(List.of(sourceUri), tier, null, null, null),
							new GreetingsProperties(null)))
			.build();
	}

	private static List<String> offered(String sourceUri, String tier) {
		return namesOf(new A2uiSourceSkills(sourceUri, TrustTier.valueOf(tier.toUpperCase(Locale.ROOT))));
	}

	private static List<String> namesOf(A2uiSourceSkills skills) {
		return skills.skills().stream().map(skill -> skill.name()).toList();
	}

	// A spec in the shape the runtime's own test specs carry: manifest, goal, one action
	// step over UserInput. The tool group is optional — null declares none.
	private static Path writeSpec(Path spec, String name, String goal, String toolGroup) throws IOException {
		Files.createDirectories(spec.resolve("steps"));
		// The validator requires the types/ directory to exist even when it stays
		// empty — a spec without it is refused before its steps are ever read.
		Files.createDirectories(spec.resolve("types"));
		Files.writeString(spec.resolve("manifest.yml"), "name: " + name + "\nversion: 1.0.0\n");
		Files.writeString(spec.resolve("goal.yml"), """
				stepType: goal
				name: %s
				description: "A goal the offering test reads"
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				export: true
				""".formatted(goal));
		var groups = (toolGroup == null) ? "" : "toolGroups:\n  - " + toolGroup + "\n";
		// The prompt interpolates the declared input: a step whose prompt never names
		// its input is refused by the validator, and a refused spec is no spec at all.
		Files.writeString(spec.resolve("steps/do.yml"), """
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
		return spec;
	}

}
