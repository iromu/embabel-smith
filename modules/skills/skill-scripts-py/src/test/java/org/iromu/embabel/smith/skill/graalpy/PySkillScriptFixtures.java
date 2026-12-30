/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.graalpy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.embabel.agent.skills.script.ScriptLanguage;
import com.embabel.agent.skills.script.SkillScript;

/**
 * A one-off skill folder carrying one Python script, addressed as a {@link SkillScript}.
 *
 * @author Ivan Rodriguez
 */
final class PySkillScriptFixtures {

	private PySkillScriptFixtures() {
	}

	/**
	 * Create a parent directory holding one skill folder with one script.
	 * @param skillName the skill name, which must equal its folder name
	 * @param fileName the script file name, e.g. {@code run.py}
	 * @param source the script source
	 * @return the skills root the skill folder sits in
	 */
	static Path skillDir(String skillName, String fileName, String source) {
		try {
			Path root = Files.createTempDirectory("embabel-smith-skill-script-py-");
			Path skill = root.resolve(skillName);
			Files.createDirectories(skill.resolve("scripts"));
			Files.writeString(skill.resolve("scripts").resolve(fileName), source, StandardCharsets.UTF_8);
			return root;
		}
		catch (Exception ex) {
			throw new IllegalStateException("Could not build the test skill '" + skillName + "': " + ex.getMessage(),
					ex);
		}
	}

	/**
	 * Address a script inside a fixture skill, the way Embabel's loader would.
	 * @param skillsRoot the directory {@link #skillDir} returned
	 * @param skillName the skill folder name
	 * @param fileName the script file name
	 * @return the script handle to hand an engine
	 */
	static SkillScript script(Path skillsRoot, String skillName, String fileName) {
		return new SkillScript(skillName, fileName, ScriptLanguage.PYTHON, skillsRoot.resolve(skillName));
	}

}
