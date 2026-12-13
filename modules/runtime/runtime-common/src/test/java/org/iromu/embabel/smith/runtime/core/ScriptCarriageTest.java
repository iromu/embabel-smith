/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.embabel.agent.skills.script.NoOpExecutionEngine;
import com.embabel.agent.skills.script.ProcessSkillScriptExecutionEngine;
import com.embabel.agent.spec.yml.YmlStepSpecRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class ScriptCarriageTest {

	@TempDir
	Path tmp;

	@Test
	void aPackCarryingNoScriptSaysNoneCarriedRatherThanWithheld() throws IOException {
		PackSkills carried = PackSkills.at(scriptsIn(false), "survey",
				ProcessSkillScriptExecutionEngine.confinedTo(this.tmp.toString()));

		assertThat(scriptLine(carried)).as("an engine that runs scripts, but nothing to run").contains("none carried");
		assertThat(scriptLine(carried)).as("and nothing withheld, because the engine does execute")
			.doesNotContain("not executed");
		assertThat(offers(scriptsIn(false), ProcessSkillScriptExecutionEngine.confinedTo(this.tmp.toString())))
			.as("while the step is still handed no script, which is what the model sees")
			.containsExactly("locate offers no script tool");
	}

	@Test
	void aPackSwitchedOffSaysItCarriesThemAfterAll() throws IOException {
		PackSkills carried = PackSkills.at(scriptsIn(true), "survey", NoOpExecutionEngine.INSTANCE);

		assertThat(scriptLine(carried)).as("the scripts are there, the switch is what stops them")
			.contains("this pack carries them (repo-map)")
			.contains("not executed");
		assertThat(offers(scriptsIn(true), NoOpExecutionEngine.INSTANCE)).as("and the step sees the same nothing")
			.containsExactly("locate offers no script tool");
	}

	@Test
	void carryingNothingAndBeingSwitchedOffAreTwoDifferentSentences() {
		String absent = scriptLine(PackSkills.at(scriptsIn(false), "survey",
				ProcessSkillScriptExecutionEngine.confinedTo(this.tmp.toString())));
		String withheld = scriptLine(PackSkills.at(scriptsIn(true), "survey", NoOpExecutionEngine.INSTANCE));

		assertThat(absent)
			.as("the pack with nothing to run and the pack kept from running are not told the same way: one names "
					+ "what it carries, the other names the switch")
			.isNotEqualTo(withheld);
		assertThat(absent).contains("none carried").doesNotContain("repo-map");
		assertThat(withheld).contains("repo-map").doesNotContain("none carried");
	}

	/**
	 * The one line a definition's notes state the script state in.
	 * @param carried what the run read from the pack
	 * @return the line
	 */
	private static String scriptLine(PackSkills carried) {
		List<String> states = carried.notes().stream().filter((line) -> line.contains("skill scripts")).toList();
		assertThat(states).as("exactly one line states the script state").hasSize(1);
		return states.get(0);
	}

	private List<String> offers(Path pack, com.embabel.agent.skills.script.SkillScriptExecutionEngine engine) {
		ReferenceAwareStepSpecRepository steps = new ReferenceAwareStepSpecRepository(
				new YmlStepSpecRepository(steps().toString(), List.of()),
				Map.of("locate", PackReferences.at(pack, "survey", Set.of(), engine)));
		steps.findAll();
		return steps.scriptsOffered();
	}

	/**
	 * Write a staged step directory with the one step under test, declaring the skill.
	 * @return the directory a {@code YmlStepSpecRepository} reads
	 */
	private Path steps() {
		try {
			Path dir = Files.createDirectories(this.tmp.resolve("steps"));
			Files.writeString(dir.resolve("0-locate.yml"), """
					stepType: action
					name: locate
					description: "Locate the files the request is about"
					inputTypeNames:
					  - com.embabel.agent.domain.io.UserInput
					outputTypeName: RepoMap
					toolGroups:
					  - file
					references:
					  - repo-map
					prompt: |
					  Find the files. {{userInput.content}}
					""");
			return dir;
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private Path scriptsIn(boolean withScript) {
		try {
			Path skill = Files
				.createDirectories(this.tmp.resolve((withScript ? "with" : "without") + "/skills/repo-map"));
			Files.writeString(skill.resolve("SKILL.md"),
					"---\nname: repo-map\ndescription: A skill for the test\n---\n\nRead these paths.\n");
			if (withScript) {
				Path scripts = Files.createDirectories(skill.resolve("scripts"));
				Path script = scripts.resolve("map.sh");
				Files.writeString(script, "#!/bin/bash\necho mapped\n");
				script.toFile().setExecutable(true);
			}
			Path packDir = this.tmp.resolve((withScript ? "with" : "without"));
			Files.createDirectories(packDir.resolve("steps"));
			Files.writeString(packDir.resolve("manifest.yml"), "name: survey\nversion: 0.1.0\n");
			return packDir;
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
