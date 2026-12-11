/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.skill.script;

import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import org.iromu.embabel.smith.skill.script.GraalJsSkillScriptExecutionEngine;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Installing the engine adds callable tools to a build, so enabling it is somebody's
// explicit decision — it is not on by default.
@Configuration
public class SkillScriptEngineConfiguration {

	/** The switch that installs the engine. Unset means Embabel's default behaviour. */
	public static final String ENABLED_PROPERTY = "embabel-smith.builder.skill-scripts.enabled";

	/**
	 * The in-JVM JavaScript engine, present only when the switch is on.
	 * @return the GraalJS-backed engine.
	 */
	@Bean
	@ConditionalOnProperty(name = ENABLED_PROPERTY, havingValue = "true")
	public SkillScriptExecutionEngine skillScriptExecutionEngine() {
		return new GraalJsSkillScriptExecutionEngine();
	}

}
