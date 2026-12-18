/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.ToolGroup;
import com.embabel.agent.core.ToolGroupMetadata;
import com.embabel.agent.core.ToolGroupRequirement;
import com.embabel.agent.core.ToolGroupResolution;
import org.iromu.embabel.smith.runtime.TestPacks;
import org.iromu.embabel.smith.tools.coding.CodingToolGroups;
import org.iromu.embabel.smith.tools.coding.CodingToolsBootReport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

// Pins what a plain boot resolves, so a platform change fails the build instead of quietly widening a pack's reach.
@SpringBootTest(properties = { "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=test",
		"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model" })
class ResolvedToolGroupsIT {

	private static final List<String> PINNED_DEFAULT_ROLES = List.of("file", "math");

	/**
	 * The roles the probe asks about by name: the nine this change names, plus the five
	 * builder roles not already in that list ({@code validate} is in both).
	 */
	private static final List<String> PROBED_ROLES = List.of("file", "shell", "search", "web", "math", "chat",
			"AppleScript", "validate", "github", "process", "blueprint", "library", "security", "traces");

	@Autowired
	private AgentPlatform platform;

	@Test
	void printsAndResolvesEveryNamedRole() {
		List<String> available = availableRoles(this.platform);
		System.out.println("[toolgroups] availableToolGroups() = " + available);
		Map<String, String> outcomes = resolveRoles(this.platform, PROBED_ROLES);
		outcomes.forEach((role, outcome) -> System.out.println("[toolgroups]   " + role + " -> " + outcome));
	}

	@Test
	void pinsTheRolesARuntimeResolvesWithNothingConfigured() {
		assertThat(availableRoles(this.platform)).containsExactlyInAnyOrderElementsOf(PINNED_DEFAULT_ROLES);
	}

	@Test
	void resolvingARoleOutsideThePinnedSetReportsItAsUnresolved() {
		Map<String, String> outcomes = resolveRoles(this.platform, PROBED_ROLES);
		for (String role : PROBED_ROLES) {
			assertThat(outcomes.get(role)).as("role '%s'", role)
				.startsWith(PINNED_DEFAULT_ROLES.contains(role) ? "resolves" : "unresolved");
		}
	}

	// @ConditionalOnMcpConnection keys off the property's presence, not a credential
	// check.
	@Nested
	@SpringBootTest(properties = { "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=test",
			"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
			// Presence is the whole point of the flip; /bin/true keeps the stdio client
			// from spawning a real server that would have to be killed with the test JVM.
			"spring.ai.mcp.client.stdio.connections.docker-mcp.command=/bin/true" })
	class WithAnMcpConnectionConfigured {

		/**
		 * The roles the MCP-backed {@code ToolGroupsConfiguration} beans add by property.
		 */
		private static final List<String> MCP_ADDED_ROLES = List.of("browser_automation", "github", "maps", "web");

		@Autowired
		private AgentPlatform platform;

		@Test
		void recordsWhichGroupsThePropertyAdds() {
			List<String> available = availableRoles(this.platform);
			System.out.println("[toolgroups][mcp] availableToolGroups() = " + available);
			System.out.println("[toolgroups][mcp] added over the pinned default set = "
					+ available.stream().filter((role) -> !PINNED_DEFAULT_ROLES.contains(role)).toList());
			Map<String, String> outcomes = resolveRoles(this.platform, PROBED_ROLES);
			outcomes.forEach((role, outcome) -> System.out.println("[toolgroups][mcp]   " + role + " -> " + outcome));

			assertThat(available).containsExactlyInAnyOrderElementsOf(
					Stream.concat(PINNED_DEFAULT_ROLES.stream(), MCP_ADDED_ROLES.stream()).toList());
		}

	}

	// Composed roles travel on a List<ToolGroup> provider bean — a channel only this boot
	// can exercise.
	@SpringBootTest(properties = { "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=test",
			"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
			"embabel-smith.tools.expose.review=file-read,search" })
	@Nested
	@DisplayName("with an operator-composed role")
	class AnOperatorComposedRole {

		// Named in full so a platform bump that renames or adds a capability fails here,
		// not silently.
		private static final List<String> COMPOSED_TOOLS = List.of("readFile", "fileCount", "fileSize", "listFiles",
				"findFiles", "findPatternInProject");

		/** Everything a composed read role must not offer, writer and command alike. */
		private static final List<String> NOT_OFFERED = List.of("createFile", "writeFile", "appendFile", "delete",
				"createDirectory", "editFile", "runCommand");

		@Autowired
		private AgentPlatform platform;

		@Test
		void theComposedRoleResolvesToASingleGroup() {
			ToolGroupResolution resolution = this.platform.getToolGroupResolver()
				.resolveToolGroup(new ToolGroupRequirement("review", Set.of(), null));
			assertThat(resolution.getResolvedToolGroup())
				.as("a role named only by a property resolves: %s", resolution.getFailureMessage())
				.isNotNull();
		}

		@Test
		void itOffersExactlyTheNamedCapabilities() {
			List<String> offered = offeredNames(resolve("review"));
			assertThat(offered).containsExactlyInAnyOrderElementsOf(COMPOSED_TOOLS);
			assertThat(offered).doesNotContainAnyElementsOf(NOT_OFFERED);
		}

		@Test
		void itAddsANameWithoutDisplacingTheGroupsTheAddonOwns() {
			assertThat(availableRoles(this.platform)).contains("review");
			assertThat(availableRoles(this.platform)).contains("file");
			assertThat(resolve("file").getMetadata().getProvider()).isEqualTo("embabel-smith");
		}

		private ToolGroup resolve(String role) {
			ToolGroup resolved = resolvedGroup(this.platform, role);
			assertThat(resolved).as("role '%s' resolves", role).isNotNull();
			return resolved;
		}

	}

	// A pack's tool-groups.yml rides the same provider channel as a composed role: the
	// declared role joins what the boot already answers, and the boot's own groups keep
	// answering theirs.
	@SpringBootTest(properties = { "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=test",
			"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model" })
	@Nested
	@DisplayName("with a pack declaring a tool group")
	class ADeclaredPackGroup {

		@DynamicPropertySource
		static void declaringSource(DynamicPropertyRegistry registry) throws IOException {
			Path library = Files.createTempDirectory("declared-toolgroups");
			TestPacks.library(library, "toolgroups-declaring");
			registry.add("embabel-smith.source", () -> "folder:" + library);
		}

		@Autowired
		private AgentPlatform platform;

		@Test
		void theDeclaredRoleJoinsTheRolesTheResolverAnswers() {
			assertThat(availableRoles(this.platform)).contains("search-tools");
		}

		@Test
		void theDeclaredRoleResolves() {
			assertThat(resolvedGroup(this.platform, "search-tools")).as("the pack's declaration reaches the resolver")
				.isNotNull();
		}

		@Test
		void theBootsOwnGroupsKeepAnsweringTheirs() {
			assertThat(availableRoles(this.platform)).contains("file", "math");
			assertThat(resolvedGroup(this.platform, "file")).isNotNull();
		}

	}

	// The platform takes the first role match: ToolGroup beans before List<ToolGroup>
	// providers, so the addon wins.
	@SpringBootTest(properties = { "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=test",
			"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
			"embabel.agent.platform.tools.includes.file.tools=anything" })
	@Nested
	@DisplayName("with upstream's includes map also claiming file")
	class UpstreamAlsoClaimsFile {

		/** The provider every group this repo's addons publish carries. */
		private static final String OUR_PROVIDER = "embabel-smith";

		@Autowired
		private AgentPlatform platform;

		@Autowired
		private CodingToolsBootReport report;

		@Test
		void theAddonsGroupIsTheOneThatAnswers() {
			ToolGroupResolution resolution = this.platform.getToolGroupResolver()
				.resolveToolGroup(new ToolGroupRequirement(CodingToolGroups.FILE_ROLE, Set.of(), null));
			assertThat(resolution.getResolvedToolGroup()).as("the addon's group, not the MCP-backed one").isNotNull();
			assertThat(resolution.getResolvedToolGroup().getMetadata().getProvider()).isEqualTo(OUR_PROVIDER);
		}

		@Test
		void theReportSaysBothHowOursArrivedAndWhatItShadowed() {
			assertThat(this.report.registeredByDefault()).contains(CodingToolGroups.FILE_ROLE);
			assertThat(this.report.shadowedByUs()).containsKey(CodingToolGroups.FILE_ROLE);
			assertThat(this.report.notOurs()).containsExactly("math");
		}

	}

	private static ToolGroup resolvedGroup(AgentPlatform platform, String role) {
		return platform.getToolGroupResolver()
			.resolveToolGroup(new ToolGroupRequirement(role, Set.of(), null))
			.getResolvedToolGroup();
	}

	/**
	 * The tool names a resolved group offers a model, in the group's own order.
	 * @param group the resolved group
	 * @return the offered tool names
	 */
	private static List<String> offeredNames(ToolGroup group) {
		return group.getTools().stream().map((tool) -> tool.getDefinition().getName()).toList();
	}

	/**
	 * The roles of the groups the resolver knows about, sorted for a stable print.
	 * @param platform the booted platform whose resolver to read
	 * @return the registered role names
	 */
	private static List<String> availableRoles(AgentPlatform platform) {
		return platform.getToolGroupResolver()
			.availableToolGroups()
			.stream()
			.map(ToolGroupMetadata::getRole)
			.sorted()
			.toList();
	}

	private static Map<String, String> resolveRoles(AgentPlatform platform, List<String> roles) {
		Map<String, String> outcomes = new TreeMap<>();
		for (String role : roles) {
			// The shape upstream's own call sites use: ToolGroupRequirement(role), whose
			// Kotlin defaults are an empty requiredToolNames and a null terminationScope.
			// The resolver matches on role alone, so neither default can change the
			// answer.
			ToolGroupResolution resolution = platform.getToolGroupResolver()
				.resolveToolGroup(new ToolGroupRequirement(role, Set.of(), null));
			outcomes.put(role, (resolution.getResolvedToolGroup() != null) ? "resolves"
					: "unresolved: " + resolution.getFailureMessage());
		}
		return outcomes;
	}

}
