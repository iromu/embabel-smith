/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.tools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.ToolGroup;
import com.embabel.agent.core.ToolGroupDescription;
import org.iromu.embabel.smith.builder.core.BuilderAgentSpecPaths;
import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSpecLibraryToolGroupIT {

	@TempDir
	Path workDir;

	private static ToolGroup group(ToolSurface surface) {
		return new AgentSpecLibraryToolGroup().libraryTools(surface);
	}

	private static ToolSurface openedTo(Path library) {
		ToolSurface surface = new ToolSurface();
		surface.openedLibrary(library);
		return surface;
	}

	private Path libraryWithOneSpec() throws IOException {
		Path library = this.workDir.resolve("library");
		Files.createDirectories(library.resolve("explainer"));
		new AgentSpecWriter().write(SampleAgentSpecs.explainer(), library.resolve("explainer"));
		return library;
	}

	/**
	 * The coupling the bean exists for: the registered role is a name a shipped step
	 * really declares, matched as a {@code toolGroups} list entry rather than as the word
	 * anywhere in the file — that step's prompt discusses the library in prose, and prose
	 * would make this pass without the declaration.
	 * @throws IOException when the spec is not where the other spec tests read it
	 */
	@Test
	void theRoleIsANameTheShippedSpecDeclaresAsAToolGroup() throws IOException {
		Path stepFile = BuilderAgentSpecPaths.directory("builder-agentic-blueprint")
			.resolve("steps")
			.resolve("surveyBlueprint.yml");

		assertThat(AgentSpecStepFiles.declares(stepFile, AgentSpecLibraryToolGroup.ROLE))
			.as("step file %s declares '%s' as a tool group", stepFile, AgentSpecLibraryToolGroup.ROLE)
			.isTrue();
	}

	@Test
	void theGroupIsRegisteredUnderTheRoleALibraryStepDeclares() {
		assertThat(group(new ToolSurface()).getMetadata().getRole())
			.as("the role a step's toolGroups entry resolves against, and the constant the bean states")
			.isEqualTo(AgentSpecLibraryToolGroup.ROLE)
			.isEqualTo("library");
	}

	@Test
	void theGroupCarriesTheTwoLibraryToolsAndNamesTheirArguments() {
		List<Tool> tools = group(new ToolSurface()).getTools();

		assertThat(tools).extracting((tool) -> tool.getDefinition().getName())
			.containsExactlyInAnyOrder(AgentSpecLibraryToolGroup.LIST_SPECS, AgentSpecLibraryToolGroup.RANK_SPECS);
		assertThat(tools).allSatisfy(
				(tool) -> assertThat(tool.getDefinition().getInputSchema().toJsonSchema()).doesNotContain("arg0"));
		assertThat(tools.get(1).getDefinition().getInputSchema().getParameters()).extracting(Tool.Parameter::getName)
			.containsExactly(AgentSpecLibraryToolGroup.QUERY);
	}

	@Test
	void theListingNamesTheSpecsInTheLibraryTheDriverOpened() throws IOException {
		assertThat(AgentSpecLibraryToolGroup.listing(openedTo(libraryWithOneSpec()))).contains("explainer")
			.contains("validated=true");
	}

	@Test
	void theListingSaysSoWhenTheBuildWasGivenNoLibrary() {
		assertThat(AgentSpecLibraryToolGroup.listing(new ToolSurface())).contains("no spec library");
	}

	@Test
	void theRankingIsTheBuildersOwnScorerAppliedToTheOpenedLibrary() throws IOException {
		String ranking = AgentSpecLibraryToolGroup.ranking(openedTo(libraryWithOneSpec()), "explainer");

		assertThat(ranking).as("a spec whose name matches the task is reported with its score")
			.contains("explainer")
			.contains("—");
	}

	@Test
	void theRankingRefusesToGuessATaskItWasNotGiven() {
		assertThat(AgentSpecLibraryToolGroup.ranking(openedTo(this.workDir), ""))
			.as("no query, no ranking, and the reason")
			.contains(AgentSpecLibraryToolGroup.QUERY);
	}

	@Test
	void theRankingIsBoundedToTheHitsItReports() throws IOException {
		assertThat(AgentSpecLibraryToolGroup.ranking(openedTo(libraryWithOneSpec()), "explainer topic"))
			.as("at most TOP_K hits, and this library holds one")
			.startsWith("1 library specs ranked");
	}

	/**
	 * Offline: reads the registry the context filled from its {@code ToolGroup} beans.
	 */
	@Nested
	@SpringBootTest
	class OnABootedPlatform {

		@Autowired
		AgentPlatform platform;

		@Test
		void theBootedPlatformPublishesTheLibraryGroupAStepCanDeclare() {
			List<String> roles = this.platform.getToolGroupResolver()
				.availableToolGroups()
				.stream()
				.map(ToolGroupDescription::getRole)
				.toList();

			assertThat(roles).as("roles the platform can resolve a toolGroups entry to")
				.contains(AgentSpecLibraryToolGroup.ROLE);
		}

	}

}
