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
import com.embabel.agent.skills.script.NoOpExecutionEngine;
import com.embabel.agent.skills.script.ProcessSkillScriptExecutionEngine;
import com.embabel.agent.skills.script.ScriptExecutionResult;
import com.embabel.agent.skills.script.ScriptLanguage;
import com.embabel.agent.skills.script.SkillScript;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class ScriptRefusalTest {

	@TempDir
	Path tmp;

	@Test
	void anEngineThatDoesNotTakeTheLanguageRefusesTheScriptByFileSkillAndLanguage() throws IOException {
		Path spec = specWith("list.sh", "plot.py");
		AgentSpecSkills carried = AgentSpecSkills.at(spec, "gate", new BashOnly());

		assertThat(names(carried)).as("the script the engine does take is offered as a tool").contains("gatework_list");
		assertThat(names(carried)).as("and the one it does not take is not").doesNotContain("gatework_plot");
		assertThat(carried.notes())
			.as("the refusal is a line of the report, naming the file, the skill and the language it is in")
			.anyMatch((line) -> line.contains("plot.py") && line.contains("gatework") && line.contains("PYTHON")
					&& line.contains("offered as no tool"));
	}

	@Test
	void aScriptInTheTableKnowsNothingAboutIsNamedWithItsExtension() throws IOException {
		Path spec = specWith("list.sh", "notes.ps1");
		AgentSpecSkills carried = AgentSpecSkills.at(spec, "gate",
				ProcessSkillScriptExecutionEngine.confinedTo(spec.toString()));

		assertThat(names(carried)).as("the recognised script is offered by the real engine").contains("gatework_list");
		assertThat(names(carried)).as("and the one with no language at all is not").doesNotContain("gatework_notes");
		assertThat(carried.notes()).as("named by file and by the extension nothing maps, because no hook ever saw it")
			.anyMatch((line) -> line.contains("notes.ps1") && line.contains("ps1")
					&& line.contains("no language the platform knows"));
	}

	@Test
	void theDefaultStateNamesNoRefusalsBecauseItOfferedNothingToRefuse() throws IOException {
		Path spec = specWith("list.sh", "plot.py", "notes.ps1");
		AgentSpecSkills carried = AgentSpecSkills.at(spec, "gate", NoOpExecutionEngine.INSTANCE);

		assertThat(names(carried)).as("no engine, so no script tool of any kind")
			.containsExactlyInAnyOrder("activate", "listResources", "readResource");
		assertThat(carried.notes()).as("and no refusal is claimed")
			.noneMatch((line) -> line.contains("offered as no tool"));
		assertThat(carried.notes()).as("while the run still says scripts are not executing, naming the switch")
			.anyMatch((line) -> line.contains("skill scripts") && line.contains("not executed")
					&& line.contains(AgentSpecSkills.SCRIPT_ENGINE_PROPERTY));
	}

	/**
	 * The callable names one definition's skills are offered under.
	 * @param carried what the run read from the spec
	 * @return the tool names
	 */
	private static List<String> names(AgentSpecSkills carried) {
		Skills skills = (Skills) carried.carried().values().iterator().next();
		return skills.tools().stream().map(Tool::getDefinition).map(Tool.Definition::getName).toList();
	}

	private Path specWith(String... files) throws IOException {
		Path skill = this.tmp.resolve("spec").resolve("skills").resolve("gatework");
		Path scripts = skill.resolve("scripts");
		Files.createDirectories(scripts);
		Files.writeString(skill.resolve("SKILL.md"), "---\nname: gatework\ndescription: Carries scripts\n---\n\n"
				+ "One of these runs; the others are here to be refused.\n");
		for (String file : files) {
			Files.writeString(scripts.resolve(file), "echo 1\n");
		}
		return this.tmp.resolve("spec");
	}

	private static final class BashOnly implements SkillScriptExecutionEngine {

		@Override
		public Set<ScriptLanguage> supportedLanguages() {
			return Set.of(ScriptLanguage.BASH);
		}

		@Override
		public ScriptExecutionResult execute(SkillScript script, List<String> args, String stdin,
				List<? extends Path> inputFiles) {
			throw new UnsupportedOperationException("this test asks what is offered, never what running would do");
		}

	}

}
