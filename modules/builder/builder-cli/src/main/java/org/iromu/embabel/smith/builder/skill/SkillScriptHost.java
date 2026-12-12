/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.skill;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import com.embabel.agent.skills.Skills;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;

// The folder outlives the call on purpose: the tool list reads scripts/ from disk at call
// time, so deleting it when the run ends would silently drop the script tool.
public final class SkillScriptHost {

	private final SkillScriptExecutionEngine engine;

	private Path root;

	public SkillScriptHost(SkillScriptExecutionEngine engine) {
		this.engine = engine;
	}

	/**
	 * The skill as a callable capability.
	 * @param skill the skill under evaluation
	 * @return the pack to attach to a model call, offering this skill's scripts as tools
	 * @throws IOException if the scratch folder could not be written
	 */
	public Skills skillsFor(Skill skill) throws IOException {
		Path folder = root().resolve(skill.name());
		Files.createDirectories(folder);
		Files.writeString(folder.resolve("SKILL.md"), skill.toSkillMd(), StandardCharsets.UTF_8);
		for (SkillScript script : skill.scripts()) {
			// Confined to scripts/<name>.js by SkillScript, so it lands inside the folder
			// above whatever the model declared.
			Path target = folder.resolve(script.path());
			Files.createDirectories(target.getParent());
			Files.writeString(target, script.content(), StandardCharsets.UTF_8);
		}
		disposeOnExit(folder);
		return new Skills(skill.name(), skill.description(), List.of()).withLocalSkills(root().toString())
			.withScriptExecutionEngine(this.engine);
	}

	/**
	 * Queues the scratch folder for removal at exit: it must stay readable for as long as
	 * a reference made from it can still be asked for its tools.
	 * @param folder the folder just written.
	 * @throws IOException if the folder could not be listed.
	 */
	private static void disposeOnExit(Path folder) throws IOException {
		try (Stream<Path> paths = Files.walk(folder)) {
			paths.forEach((path) -> path.toFile().deleteOnExit());
		}
	}

	private Path root() throws IOException {
		if (this.root == null) {
			this.root = Files.createTempDirectory("embabel-smith-skill-host");
			this.root.toFile().deleteOnExit();
		}
		return this.root;
	}

}
