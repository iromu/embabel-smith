/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.embabel.smith.runtime.core.LifecycleSidecar;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The offering endpoint: {@code GET /api/goals} answers with a plain JSON array of the
 * goal names this deployment would accept, filtered by the same per-pack checks a run
 * applies — the lifecycle exclusion {@code RuntimeCore.ingest} makes before a pack is
 * ever read, and the tier predicate {@code SpecSourceSkills} uses before a skill is
 * advertised. The surface offers only what a run would accept, so the page cannot present
 * a goal whose run this module would refuse. {@code GET /api/status} reports the same
 * source's readability as data — 200 with the verdict named — where the goals endpoint
 * raises.
 *
 * <p>
 * The endpoint reads the file system and its own tier — never the run service or the
 * booted application — so each case constructs the controller over its own fixture source
 * and drives it through MockMvc, rather than booting the whole application the run tests
 * boot. The last cases read the catalog the module runs by default, and pin the caching
 * discipline the offering follows: an unreadable source raises naming it, and the raise
 * is not remembered, so a source that arrives later is offered.
 *
 * @author Ivan Rodriguez
 */
class SurfaceOffersOnlyWhatARunWouldAcceptTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@TempDir
	Path library;

	@Test
	void aRetiredPackIsNotOfferedWhileAHealthyPackIs() throws Exception {
		writePack(library.resolve("healthy"), "healthy-pack", "healthyPackGoal", null);
		Path retired = writePack(library.resolve("retired"), "retired-pack", "retiredPackGoal", null);
		Files.writeString(retired.resolve(LifecycleSidecar.FILE_NAME), "state: retired\n");

		var offered = offered(controllerOver("folder:" + library, "HIGH"));
		// The control: the filter is not blanket — a healthy pack beside the retired
		// one is offered, so the retired pack's absence is the lifecycle check's doing.
		assertThat(offered).contains("healthyPackGoal").doesNotContain("retiredPackGoal");
	}

	@Test
	void aPackWhoseToolGroupTheTierForbidsIsNotOfferedWhileAnAllowedOneIs() throws Exception {
		writePack(library.resolve("plain"), "plain-pack", "plainPackGoal", null);
		// The combination the module's own refusal states already demonstrate: the
		// shell tool group under STANDARD, the shell-runner pack's shape.
		writePack(library.resolve("shell"), "shell-pack", "shellPackGoal", "shell");

		var offered = offered(controllerOver("folder:" + library, "STANDARD"));
		assertThat(offered).contains("plainPackGoal").doesNotContain("shellPackGoal");
	}

	@Test
	void thePlainSourceIsOfferedWholeUnderTheTierTheModuleBootsWith() throws Exception {
		// The catalog the module runs by default: the seven flat packs, whose goals are
		// the whole exported set under HIGH — the tier allows every tool group, so
		// arithmetic's math and shell-runner's shell travel with the rest. The catalog's
		// folders of definitions (coding-agent/, skill-first-agent/) are not flat packs,
		// and a folder source passes them by without a word.
		var offered = offered(controllerOver("folder:../../agent-specs", "HIGH"));
		assertThat(offered).containsExactlyInAnyOrder("arithmeticAnswered", "cliDone", "domainAnswer",
				"explainerComplete", "explainerDone", "topicBriefProduced", "topicExtracted");
	}

	@Test
	void anUnreadableSourceRaisesNamingIt() {
		var missing = library.resolve("not-yet");
		var mvc = controllerOver("folder:" + missing, "HIGH");
		var thrown = catchThrowable(() -> mvc.perform(get("/api/goals")));
		// MockMvc may wrap the raise in a servlet exception, so the IllegalStateException
		// is picked out of the chain rather than assumed to be the outermost.
		IllegalStateException raised = null;
		for (var cause = thrown; cause != null; cause = cause.getCause()) {
			if (cause instanceof IllegalStateException ex) {
				raised = ex;
				break;
			}
		}
		assertThat(raised).as("the unreadable source raises, naming it").isNotNull();
		assertThat(raised).hasMessageContaining("folder:" + missing);
	}

	@Test
	void aFailureIsNotCachedSoTheEndpointRecoversWhenTheSourceArrives() throws Exception {
		var late = library.resolve("late");
		var mvc = controllerOver("folder:" + late, "HIGH");
		// The first read raises, and the raise must not wedge the endpoint: only a
		// successful read is cached.
		assertThat(catchThrowable(() -> mvc.perform(get("/api/goals")))).isNotNull();
		writePack(late.resolve("late-pack"), "late-pack", "latePackGoal", null);
		assertThat(offered(mvc)).containsExactly("latePackGoal");
	}

	@Test
	void statusReportsAnUnreadableSourceWithoutRaising() throws Exception {
		var mvc = controllerOver("folder:" + library.resolve("not-yet"), "HIGH");
		var body = mvc.perform(get("/api/status"))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		// The control the goals endpoint cannot give: the same unreadable source that
		// raises there is named here, as data rather than as a failure.
		assertThat(body).contains("\"source\":\"folder:" + library.resolve("not-yet") + "\"")
			.contains("\"sourceReadable\":false");
	}

	@Test
	void statusReportsAReadableSourceAsSuch() throws Exception {
		writePack(library.resolve("healthy"), "healthy-pack", "healthyPackGoal", null);
		var body = controllerOver("folder:" + library, "HIGH").perform(get("/api/status"))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		assertThat(body).contains("\"status\":\"UP\"").contains("\"sourceReadable\":true");
	}

	private static MockMvc controllerOver(String sourceUri, String tier) {
		return MockMvcBuilders.standaloneSetup(new A2uiController(null, sourceUri, tier)).build();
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

	// A pack in the shape the runtime's own test packs carry: manifest, goal, one action
	// step over UserInput. The tool group is optional — null declares none.
	private static Path writePack(Path pack, String name, String goal, String toolGroup) throws IOException {
		Files.createDirectories(pack.resolve("steps"));
		// The validator requires the types/ directory to exist even when it stays
		// empty — a pack without it is refused before its steps are ever read.
		Files.createDirectories(pack.resolve("types"));
		Files.writeString(pack.resolve("manifest.yml"), "name: " + name + "\nversion: 1.0.0\n");
		Files.writeString(pack.resolve("goal.yml"), """
				stepType: goal
				name: %s
				description: "A goal the offering test reads"
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				export: true
				""".formatted(goal));
		var groups = (toolGroup == null) ? "" : "toolGroups:\n  - " + toolGroup + "\n";
		// The prompt interpolates the declared input: a step whose prompt never names
		// its input is refused by the validator, and a refused pack is no pack at all.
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
