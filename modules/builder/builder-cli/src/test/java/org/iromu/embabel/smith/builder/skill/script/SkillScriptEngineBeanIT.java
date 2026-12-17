/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.skill.script;

import java.util.List;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.ToolGroupDescription;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import org.iromu.embabel.smith.skill.graalpy.GraalPySkillScriptExecutionEngine;
import org.iromu.embabel.smith.skill.script.GraalJsSkillScriptExecutionEngine;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class SkillScriptEngineBeanIT {

	// Booted with the property absent as well as set: @ConditionalOnProperty's
	// matchIfMissing default is a one-word setting a later edit flips, and only a boot
	// notices.
	private static final List<String> ORDINARY_TOOL_LIST = List.of("validate", "blueprint", "library", "security",
			"traces", "process", "math");

	@Autowired
	private ApplicationContext context;

	@Autowired
	private AgentPlatform platform;

	@Test
	void noScriptEngineIsInstalledInTheDefaultBuild() {
		assertThat(this.context.getBeanNamesForType(SkillScriptExecutionEngine.class))
			.as("script engines with no property set")
			.isEmpty();
		assertThat(this.context.getBeanNamesForType(GraalJsSkillScriptExecutionEngine.class))
			.as("the GraalJS engine is not there under its own type either")
			.isEmpty();
	}

	@Test
	void theOrdinaryBuildsToolListIsTheListItWas() {
		assertThat(roles()).containsExactlyInAnyOrderElementsOf(ORDINARY_TOOL_LIST);
	}

	@Nested
	@TestPropertySource(properties = SkillScriptEngineConfiguration.ENABLED_PROPERTY + "=true")
	class EngineEnabled {

		@Test
		void theSwitchPublishesTheEngineUnderEmbabelsOwnSeamType() {
			assertThat(context.getBeanNamesForType(SkillScriptExecutionEngine.class))
				.as("script engines with the switch on")
				.isNotEmpty();
			assertThat(context.getBean(SkillScriptExecutionEngine.class))
				.isInstanceOf(GraalJsSkillScriptExecutionEngine.class);
		}

		@Test
		void installingTheEngineAddsNoToolGroupToTheSurface() {
			// Byte-identical to the default boot: the engine is not a ToolGroup, so what
			// a step can declare does not move when the engine arrives.
			assertThat(roles()).containsExactlyInAnyOrderElementsOf(ORDINARY_TOOL_LIST);
		}

	}

	@Nested
	@TestPropertySource(properties = { SkillScriptEngineConfiguration.ENABLED_PROPERTY + "=true",
			SkillScriptEngineConfiguration.ENGINE_PROPERTY + "=" + SkillScriptEngineConfiguration.GRAALPY })
	class EngineSetToGraalPy {

		@Test
		void theEnginePropertyPublishesTheGraalPyEngineUnderTheSameSeamType() {
			assertThat(context.getBean(SkillScriptExecutionEngine.class))
				.isInstanceOf(GraalPySkillScriptExecutionEngine.class);
		}

	}

	private List<String> roles() {
		return this.platform.getToolGroupResolver()
			.availableToolGroups()
			.stream()
			.map(ToolGroupDescription::getRole)
			.toList();
	}

}
