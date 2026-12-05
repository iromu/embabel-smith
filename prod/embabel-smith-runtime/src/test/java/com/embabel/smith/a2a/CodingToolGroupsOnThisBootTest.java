/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2a;

import java.util.List;
import java.util.Set;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.ToolGroupMetadata;
import com.embabel.agent.core.ToolGroupRequirement;
import com.embabel.agent.core.ToolGroupResolution;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the runtime's own boot offers a served run, read from the resolver.
 *
 * <p>
 * This is the same question {@code CodingToolGroupsAbsentTest} in
 * {@code embabel-smith-studio} asks from a dependent's side, and it has the opposite
 * answer here on purpose. {@code embabel-smith-tools-coding} is a <i>provided</i>
 * dependency of this module, and a provided edge stops at the module that declares it
 * while still shipping inside that module's own executable jar — so the process that
 * serves runs is the one process in this repository that does register {@code file},
 * exactly as the retired {@code smith run} command's boot did. A served request therefore
 * meets the same tier gate against the same group list a command line did, which is the
 * property the surface had to keep when the surface moved here. What the studio test
 * proves is the other half of the same edge: a module that depends on this one inherits
 * none of it.
 *
 * <p>
 * <b>Why the resolver is asked rather than the classpath alone.</b> A classpath grep says
 * what is present, not what a run can use; the question a pack author cares about is
 * whether {@code resolveToolGroup} answers for the role its step names. So the primary
 * assertions go through the platform, and the classpath check below is the type check
 * that explains the result — the addon is here, which is why {@code file} resolves.
 *
 * <p>
 * {@code shell} is the role with no provider on this boot, and it carries the half that
 * keeps the {@code file} assertion from being an accident: a role nothing registers is
 * answered with a stated reason rather than a silent null, so a resolution that came back
 * empty here would say the resolver was never populated rather than say this boot lacks
 * one tool. Upstream's own {@code math} role is the second control, registered by the
 * platform's auto-configuration rather than by anything in this repository.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1",
				"OPENAI_CUSTOM_API_KEY=sk-a2a-test", "OPENAI_CUSTOM_MODELS=a2a-test-model",
				"embabel.models.default-llm=a2a-test-model", })
class CodingToolGroupsOnThisBootTest {

	/** The role this boot's provided addon registers. */
	private static final String PROVIDED_CODING_ROLE = "file";

	/** A coding role nothing on this boot provides, which the resolver has to explain. */
	private static final String UNPROVIDED_CODING_ROLE = "shell";

	@Autowired
	private AgentPlatform platform;

	@Test
	@DisplayName("the coding addon is on this boot's classpath")
	void theEdgeUnderTestIsTheProvidedOne() {
		assertThat(present("com.embabel.smith.runtime.SmithRuntimeApplication")).as("runtime on the classpath")
			.isTrue();
		// Provided, not absent: provided keeps the jar off a dependent's compile
		// classpath
		// and inside this module's own boot.
		assertThat(present("com.embabel.smith.tools.coding.CodingToolsAutoConfiguration"))
			.as("coding addon on the classpath")
			.isTrue();
	}

	@Test
	void theCodingRoleThisBootProvidesResolves() {
		assertThat(availableRoles()).as("roles registered on this boot").contains(PROVIDED_CODING_ROLE);
		assertThat(resolve(PROVIDED_CODING_ROLE).getResolvedToolGroup())
			.as("group resolved for role '%s'", PROVIDED_CODING_ROLE)
			.isNotNull();
	}

	@Test
	void aRoleNothingHereProvidesIsAnsweredWithAnExplanationRatherThanAGroup() {
		assertThat(availableRoles()).as("roles registered on this boot").doesNotContain(UNPROVIDED_CODING_ROLE);

		ToolGroupResolution resolution = resolve(UNPROVIDED_CODING_ROLE);

		assertThat(resolution.getResolvedToolGroup()).as("group resolved for role '%s'", UNPROVIDED_CODING_ROLE)
			.isNull();
		assertThat(resolution.getFailureMessage()).as("explanation offered for role '%s'", UNPROVIDED_CODING_ROLE)
			.isNotBlank();
	}

	@Test
	@DisplayName("the resolver is live: upstream's own role still resolves here")
	void theResolverIsNotMerelyEmpty() {
		assertThat(availableRoles()).as("roles a live resolver registers here").isNotEmpty();
		assertThat(resolve("math").getResolvedToolGroup()).as("upstream's math role").isNotNull();
	}

	private ToolGroupResolution resolve(String role) {
		return this.platform.getToolGroupResolver().resolveToolGroup(new ToolGroupRequirement(role, Set.of(), null));
	}

	private List<String> availableRoles() {
		return this.platform.getToolGroupResolver()
			.availableToolGroups()
			.stream()
			.map(ToolGroupMetadata::getRole)
			.sorted()
			.toList();
	}

	private static boolean present(String className) {
		try {
			Class.forName(className, false, CodingToolGroupsOnThisBootTest.class.getClassLoader());
			return true;
		}
		catch (ClassNotFoundException ex) {
			return false;
		}
	}

}
