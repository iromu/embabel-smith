/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.tools;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.ToolGroup;
import com.embabel.agent.core.ToolGroupDescription;
import com.embabel.agent.spi.support.RegistryToolGroupResolver;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

// The assertion is an exact set, not a containment: an Embabel bump that auto-registers a file- or process-backed group must fail here, so a widened reach stays a decision somebody had to make.
@SpringBootTest
class ExposedToolGroupsIT {

	@Autowired
	AgentPlatform platform;

	@Test
	void theBootedResolverIsTheRegistrySpringFillsFromToolGroupBeans() {
		assertThat(this.platform.getToolGroupResolver().getClass().getName())
			.as("the resolver a declared role is resolved against")
			.isEqualTo(RegistryToolGroupResolver.class.getName());
	}

	@Test
	void theResolvableRolesAreExactlyTheBuilderGroupsPlusTheOneUpstreamRegisters() {
		List<String> roles = roles();

		// Literals, deliberately: a set stated through the ROLE constants would move with
		// a rename and stop being a pin. This is the assertion that makes a widened or
		// narrowed surface someone's decision.
		assertThat(roles).as("every role a builder spec's toolGroups entry could resolve to")
			.containsExactlyInAnyOrder("validate", "blueprint", "library", "security", "traces", "process", "math");
	}

	/**
	 * The containment claim, stated as an absence with a control: no group here is backed
	 * by upstream's file or process tools. The control is that the same assertion does
	 * find the groups that <em>are</em> registered, so the list is not empty because the
	 * probe was wrong.
	 */
	@Test
	void noRegisteredGroupIsAFileProcessOrShellGroup() {
		List<String> roles = roles();

		assertThat(roles).as("roles that would hand a step a filesystem, shell or browser tool")
			.noneMatch("file shell browser_automation web maps github search osx agent"::contains);
		assertThat(roles).as("control: the assertion is reading a populated registry").contains("validate", "math");
	}

	@Test
	void everyToolPublishedHereNamesItsArgumentsRatherThanAsJavacNumbersThem() {
		List<String> offenders = groups().stream()
			.filter((group) -> !"math".equals(group.getMetadata().getRole()))
			.flatMap((group) -> group.getTools().stream())
			.filter((tool) -> tool.getDefinition().getInputSchema().toJsonSchema().contains("arg0"))
			.map((tool) -> tool.getDefinition().getName())
			.toList();

		assertThat(offenders).as("tools whose argument schema reads arg0, which binds nothing").isEmpty();
	}

	@Test
	void theRolesShippedStepsDeclareAreFourOfTheSixBuilderGroups() throws IOException {
		List<Path> stepFiles = AgentSpecStepFiles.all();
		assertThat(stepFiles).as("shipped builder step files scanned").isNotEmpty();

		List<String> declared = stepFiles.stream()
			.flatMap((file) -> declaredRoles(file).stream())
			.distinct()
			.sorted()
			.toList();

		assertThat(declared).as("group names shipped builder steps declare")
			.containsExactly("blueprint", "library", "security", "validate");
		assertThat(roles()).as("every declared name is also resolvable, so none of these is a typo")
			.containsAll(declared);
		assertThat(roles()).as("registered and awaiting a step that names them").contains("traces", "process");
	}

	private List<String> declaredRoles(Path stepFile) {
		try {
			return AgentSpecStepFiles.roles(stepFile);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Unreadable step file " + stepFile, ex);
		}
	}

	private List<String> roles() {
		return this.platform.getToolGroupResolver()
			.availableToolGroups()
			.stream()
			.map(ToolGroupDescription::getRole)
			.toList();
	}

	private List<ToolGroup> groups() {
		var resolver = this.platform.getToolGroupResolver();
		assertThat(resolver).as("the registry the groups are read from").isInstanceOf(RegistryToolGroupResolver.class);
		return List.copyOf(((RegistryToolGroupResolver) resolver).getToolGroups());
	}

}
