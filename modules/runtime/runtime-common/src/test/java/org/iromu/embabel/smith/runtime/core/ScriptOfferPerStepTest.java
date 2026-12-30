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

class ScriptOfferPerStepTest {

	@TempDir
	Path tmp;

	@Test
	void aStepAttachedToAScriptBearingContainerIsToldSo() throws IOException {
		Path spec = specWithScript();
		ReferenceAwareStepSpecRepository steps = new ReferenceAwareStepSpecRepository(
				new YmlStepSpecRepository(steps().toString(), List.of()), Map.of("locate", AgentSpecReferences.at(spec,
						"survey", Set.of(), ProcessSkillScriptExecutionEngine.confinedTo(spec.toString()))));

		steps.findAll();

		assertThat(steps.scriptsOffered()).as("the step is named, and so is the container that handed it the callable")
			.containsExactly("locate can call a script via [survey-skills]");
	}

	@Test
	void theSameStepWithTheEngineOffOffersNoScriptWhileTheSpecStillCarriesOne() throws IOException {
		Path spec = specWithScript();
		ReferenceAwareStepSpecRepository steps = new ReferenceAwareStepSpecRepository(
				new YmlStepSpecRepository(steps().toString(), List.of()),
				Map.of("locate", AgentSpecReferences.at(spec, "survey", Set.of(), NoOpExecutionEngine.INSTANCE)));

		steps.findAll();

		assertThat(steps.scriptsOffered()).as("switched off, the step is given no script to call")
			.containsExactly("locate offers no script tool");
		assertThat(AgentSpecReferences.at(spec, "survey", Set.of(), NoOpExecutionEngine.INSTANCE).notes())
			.as("while the spec still says it carries scripts, naming the skill that holds them")
			.anyMatch((line) -> line.contains("skill scripts") && line.contains("(repo-map)"));
	}

	@Test
	void aStepNamingASkillThatCarriesNoScriptIsOfferedNoneWithTheEngineOn() throws IOException {
		Path spec = specCarryingNoScript();
		ReferenceAwareStepSpecRepository steps = new ReferenceAwareStepSpecRepository(
				new YmlStepSpecRepository(steps().toString(), List.of()), Map.of("locate", AgentSpecReferences.at(spec,
						"survey", Set.of(), ProcessSkillScriptExecutionEngine.confinedTo(spec.toString()))));

		steps.findAll();

		// The engine is the same one that handed a callable in the first case, so the
		// only thing that changed is what the named skill holds. This is the leg that
		// keeps "the engine is on" from being read as "a script was offered".
		assertThat(steps.scriptsOffered()).as("a live engine does not invent a script the reference does not carry")
			.containsExactly("locate offers no script tool");
	}

	@Test
	void aStepNamingNoReferenceAtAllSaysNothingAboutScriptsEvenFromASpecThatCarriesThem() throws IOException {
		Path spec = specWithScript();
		ReferenceAwareStepSpecRepository steps = new ReferenceAwareStepSpecRepository(
				new YmlStepSpecRepository(bareSteps().toString(), List.of()), Map.of("drift", AgentSpecReferences
					.at(spec, "survey", Set.of(), ProcessSkillScriptExecutionEngine.confinedTo(spec.toString()))));

		steps.findAll();

		// Silence rather than a sentence: the spec carries a script and the engine is
		// on, so the only reason this step has nothing to say is that it named nothing.
		// The control that keeps the sentence above from being a footer every step read
		// gets printed, which the first case in this class already proves is not the
		// case either.
		assertThat(steps.scriptsOffered()).as("a step that names no reference is not told about scripts").isEmpty();
		assertThat(steps.unresolved()).as("and its silence is not a declaration it failed to answer")
			.noneMatch((line) -> line.contains("drift"));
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

	/**
	 * A definition carrying one script-bearing skill, so the only thing that differs
	 * between the two states above is the engine.
	 * @return the spec directory
	 */
	private Path specWithScript() {
		try {
			Path skill = Files.createDirectories(this.tmp.resolve("survey/skills/repo-map"));
			Files.writeString(skill.resolve("SKILL.md"),
					"---\nname: repo-map\ndescription: A skill for the test\n---\n\nRead these paths.\n");
			Path script = skill.resolve("scripts");
			Files.createDirectories(script);
			Files.writeString(script.resolve("map.sh"), "#!/bin/bash\necho mapped\n");
			script.resolve("map.sh").toFile().setExecutable(true);
			Files.createDirectories(this.tmp.resolve("survey/steps"));
			Files.writeString(this.tmp.resolve("survey/manifest.yml"), "name: survey\nversion: 0.1.0\n");
			return this.tmp.resolve("survey");
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private Path specCarryingNoScript() {
		try {
			Path skill = Files.createDirectories(this.tmp.resolve("survey/skills/repo-map"));
			Files.writeString(skill.resolve("SKILL.md"),
					"---\nname: repo-map\ndescription: A skill for the test\n---\n\nRead these paths.\n");
			Files.createDirectories(this.tmp.resolve("survey/steps"));
			Files.writeString(this.tmp.resolve("survey/manifest.yml"), "name: survey\nversion: 0.1.0\n");
			return this.tmp.resolve("survey");
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * A step directory holding one step that declares no references at all, so the only
	 * difference from {@link #steps()} is the naming the script sentence is about.
	 * @return the directory a {@code YmlStepSpecRepository} reads
	 */
	private Path bareSteps() {
		try {
			Path dir = Files.createDirectories(this.tmp.resolve("bare-steps"));
			Files.writeString(dir.resolve("0-drift.yml"), """
					stepType: action
					name: drift
					description: "Do the thing without asking for anything"
					inputTypeNames:
					  - com.embabel.agent.domain.io.UserInput
					outputTypeName: RepoMap
					toolGroups:
					  - file
					prompt: |
					  Just do it. {{userInput.content}}
					""");
			return dir;
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
