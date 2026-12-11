/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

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
 * Provided-scope coding tools still ship in this module's own jar; a dependent module
 * inherits none of it.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = A2aTestApplication.class,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1",
				"OPENAI_CUSTOM_API_KEY=sk-a2a-test", "OPENAI_CUSTOM_MODELS=a2a-test-model",
				"embabel.models.default-llm=a2a-test-model", })
class CodingToolGroupsOnThisBootIT {

	/** The role this boot's provided addon registers. */
	private static final String PROVIDED_CODING_ROLE = "file";

	/** A coding role nothing on this boot provides, which the resolver has to explain. */
	private static final String UNPROVIDED_CODING_ROLE = "shell";

	@Autowired
	private AgentPlatform platform;

	@Test
	@DisplayName("the coding addon is on this boot's classpath")
	void theEdgeUnderTestIsTheProvidedOne() {
		assertThat(present("org.iromu.embabel.smith.runtime.AgentSpecRunService")).as("runtime on the classpath")
			.isTrue();
		// Provided, not absent: provided keeps the jar off a dependent's compile
		// classpath
		// and inside this module's own boot.
		assertThat(present("org.iromu.embabel.smith.tools.coding.CodingToolsAutoConfiguration"))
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
			Class.forName(className, false, CodingToolGroupsOnThisBootIT.class.getClassLoader());
			return true;
		}
		catch (ClassNotFoundException ex) {
			return false;
		}
	}

}
