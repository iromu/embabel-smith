/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.core.ToolGroup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Composed groups arrive as one {@code List<ToolGroup>} bean, so they are absent from
 * {@code getBeansOfType(ToolGroup.class)} and the assertion reads the list bean by name.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(properties = { "spring.main.web-application-type=none",
		"embabel-smith.tools.expose.review=file-read,search", "embabel-smith.tools.expose.builder=file-write" })
class ExposeMapBootStateIT {

	private static final Path ROOT = ToolCalls.root("embabel-smith-tools-expose-");

	@Autowired
	private ApplicationContext context;

	@Autowired
	private CodingToolsBootReport report;

	@DynamicPropertySource
	static void runRoot(DynamicPropertyRegistry registry) {
		registry.add("embabel-smith.tools.coding.root", ROOT::toString);
	}

	@Test
	@DisplayName("one group per named role, and the names are the operator's")
	void eachNamedRoleGetsAGroup() {
		assertThat(roles(composed())).containsExactly("builder", "review");
	}

	@Test
	@DisplayName("the read capability composes the read surface, and no writer")
	void readOnlyCapabilityIsReadOnly() {
		List<String> offered = ToolCalls.names(group("review"));
		assertThat(offered).contains("readFile", "listFiles", "findFiles");
		assertThat(offered).doesNotContainAnyElementsOf(
				List.of("createFile", "writeFile", "appendFile", "delete", "createDirectory", "editFile"));
	}

	@Test
	@DisplayName("the write capability composes writes, with this addon's edit standing in for upstream's")
	void writeCapabilityCarriesTheAddonsEdit() {
		List<String> offered = ToolCalls.names(group("builder"));
		assertThat(offered).contains("createFile", "writeFile", "appendFile", "delete", "readFile");
		assertThat(offered).filteredOn("editFile"::equals).hasSize(1);
		assertThat(offered).doesNotHaveDuplicates();
	}

	@Test
	@DisplayName("a composed tool is confined like the addon's own two")
	void composedToolsRefuseAnEscape() {
		String answer = ToolCalls.call(ToolCalls.tool(group("review"), "readFile"), "path", "../outside.txt");
		assertThat(answer).startsWith("ERROR:").contains("path=../outside.txt").contains("root=" + ROOT);
	}

	@Test
	@DisplayName("they reach the platform as a provider list, not as group beans")
	void theyAreOnTheProviderChannel() {
		assertThat(this.context.getBeansOfType(ToolGroup.class).keySet()).containsExactly("fileToolGroup");
		assertThat(this.context.getBean("exposedToolGroups", List.class)).hasSize(2);
	}

	@Test
	@DisplayName("and the report still calls them ours, though they arrive on somebody else's channel")
	void composedRolesAreNotAttributedToOthers() {
		assertThat(this.report.notOurs()).as("roles this addon composed from the expose map").isEmpty();
		assertThat(this.report.registeredByDefault()).containsExactly(CodingToolGroups.FILE_ROLE);
		assertThat(this.report.describe()).doesNotContain("review", "builder");
	}

	@SuppressWarnings("unchecked")
	private List<ToolGroup> composed() {
		return (List<ToolGroup>) this.context.getBean("exposedToolGroups", List.class);
	}

	private static List<String> roles(List<ToolGroup> groups) {
		return groups.stream().map((group) -> group.getMetadata().getRole()).sorted().toList();
	}

	private ToolGroup group(String role) {
		return composed().stream()
			.filter((candidate) -> candidate.getMetadata().getRole().equals(role))
			.findFirst()
			.orElseThrow(() -> new AssertionError(
					"no composed group under role '" + role + "'; roles " + roles(composed())));
	}

}
