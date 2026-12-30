/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.skills.Skills;
import com.embabel.agent.skills.script.ProcessSkillScriptExecutionEngine;
import com.embabel.agent.skills.support.LoadedSkill;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

// Skills defaults to the platform's NoOpExecutionEngine — with no engine handed over, no script tool is offered.
class AgentSpecSkillsScriptToolTest {

	/** The three tools a skill reference offers without any script engine. */
	private static final Set<String> WITHOUT_SCRIPT_TOOLS = Set.of("activate", "listResources", "readResource");

	@TempDir
	Path tmp;

	@Test
	void aScriptBearingSkillIsLoadedAndCarriesItsScript() throws IOException {
		Skills skills = skillsOf(scriptBearingSpec());

		assertThat(skills.getSkills()).as("the fixture really loaded")
			.extracting(LoadedSkill::getName)
			.containsExactly("counter");
		assertThat(skills.getSkills().get(0).hasScripts()).as("and the loader really saw the script in it").isTrue();
	}

	@Test
	void nothingConfiguredOffersNoScriptTool() throws IOException {
		Skills skills = skillsOf(scriptBearingSpec());

		assertThat(names(skills)).as("a skill folder on the classpath is not a script tool being offered")
			.containsExactlyInAnyOrderElementsOf(WITHOUT_SCRIPT_TOOLS);
	}

	@Test
	void theSameReferenceOffersTheScriptToolOnceAnEngineIsAttached() throws IOException {
		Path spec = scriptBearingSpec();
		Skills skills = skillsOf(spec)
			.withScriptExecutionEngine(ProcessSkillScriptExecutionEngine.confinedTo(spec.toString()));

		assertThat(names(skills)).as("the same reference, with the platform's own engine, offers the script")
			.contains("counter_count");
		assertThat(names(skills)).containsAll(WITHOUT_SCRIPT_TOOLS);
	}

	@Test
	void anEngineHandedToTheLoaderIsTheEngineTheStepsGet() throws IOException {
		Path spec = scriptBearingSpec();
		AgentSpecSkills carried = AgentSpecSkills.at(spec, "scripttool",
				ProcessSkillScriptExecutionEngine.confinedTo(spec.toString()));
		Skills skills = (Skills) carried.carried().values().iterator().next();

		assertThat(names(skills))
			.as("the route a run takes: an engine arriving as an argument, not attached afterwards")
			.contains("counter_count");
		assertThat(carried.notes()).as("and the report says scripts are offered, naming what decided it")
			.anyMatch((line) -> line.contains("skill scripts") && line.contains(AgentSpecSkills.SCRIPT_ENGINE_PROPERTY)
					&& !line.contains("not executed"));
	}

	/**
	 * Read one spec's skills the way a run does, and take the container it offers under.
	 * @param spec the definition's directory
	 * @return the skills reference the run would put in front of its steps
	 */
	private Skills skillsOf(Path spec) {
		AgentSpecSkills carried = AgentSpecSkills.at(spec, "scripttool");
		return (Skills) carried.carried().values().iterator().next();
	}

	/**
	 * A definition whose own {@code skills/} holds one skill with one script.
	 * @return the spec directory
	 * @throws IOException if the fixture cannot be written
	 */
	private Path scriptBearingSpec() throws IOException {
		Path skill = tmp.resolve("skills").resolve("counter");
		Files.createDirectories(skill.resolve("scripts"));
		Files.writeString(skill.resolve("SKILL.md"), "---\nname: counter\ndescription: Counts things\n---\n\n"
				+ "Run the counter over the paths you were given.\n");
		Files.writeString(skill.resolve("scripts").resolve("count.sh"), "echo 1\n");
		return tmp;
	}

	/**
	 * The callable names a reference offers.
	 * @param skills the reference
	 * @return its tool names
	 */
	private static List<String> names(Skills skills) {
		return skills.tools().stream().map(Tool::getDefinition).map(Tool.Definition::getName).toList();
	}

}
