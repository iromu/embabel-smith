/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.skill.script;

import java.util.List;
import java.util.Locale;

import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import org.graalvm.nativeimage.ImageInfo;
import org.iromu.embabel.smith.skill.graalpy.GraalPySkillScriptExecutionEngine;
import org.iromu.embabel.smith.skill.script.GraalJsSkillScriptExecutionEngine;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

// Installing the engine adds callable tools to a build, so enabling it is somebody's
// explicit decision — it is not on by default.
@Configuration
public class SkillScriptEngineConfiguration {

	/** The switch that installs the engine. Unset means Embabel's default behaviour. */
	public static final String ENABLED_PROPERTY = "embabel-smith.builder.skill-scripts.enabled";

	/** Which interpreter the installed engine runs; {@link #GRAALJS} when unset. */
	public static final String ENGINE_PROPERTY = "embabel-smith.builder.skill-scripts.engine";

	/** The JavaScript choice, and the default when the engine property is unset. */
	public static final String GRAALJS = "graaljs";

	/**
	 * The Python choice. GraalPy has no native-image support, so it is refused in a
	 * native binary.
	 */
	public static final String GRAALPY = "graalpy";

	/** A list, not a set, so the refusal names the choices in a readable order. */
	public static final List<String> CHOICES = List.of(GRAALJS, GRAALPY);

	/**
	 * The in-JVM engine, present only when the switch is on; one language per builder
	 * instance.
	 * @param environment the boot's environment, read for the engine choice
	 * @return the selected engine.
	 */
	@Bean
	@ConditionalOnProperty(name = ENABLED_PROPERTY, havingValue = "true")
	public SkillScriptExecutionEngine skillScriptExecutionEngine(Environment environment) {
		return engine(environment.getProperty(ENGINE_PROPERTY, GRAALJS).trim().toLowerCase(Locale.ROOT));
	}

	static SkillScriptExecutionEngine engine(String choice) {
		return switch (choice) {
			case GRAALJS -> new GraalJsSkillScriptExecutionEngine();
			case GRAALPY -> graalpyEngine();
			default -> throw new IllegalStateException(ENGINE_PROPERTY + "='" + choice + "' names no script engine."
					+ " The choices are " + CHOICES + ". Nothing was installed, and an unrecognised value is refused"
					+ " rather than read as '" + GRAALJS + "', because a typo that fell through would look like the"
					+ " default had been asked for.");
		};
	}

	private static SkillScriptExecutionEngine graalpyEngine() {
		if (ImageInfo.inImageCode()) {
			throw new IllegalStateException(ENGINE_PROPERTY + "='" + GRAALPY + "' asks for scripts to run in the"
					+ " embedded GraalPy interpreter, and GraalPy has no native-image support: this is a native"
					+ " binary, so no Python language was ever compiled into it. Refusing rather than installing an"
					+ " engine whose first script would fail.");
		}
		return new GraalPySkillScriptExecutionEngine();
	}

}
