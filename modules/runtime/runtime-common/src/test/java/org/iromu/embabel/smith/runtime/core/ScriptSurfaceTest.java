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

import com.embabel.agent.api.reference.LlmReference;
import com.embabel.agent.skills.Skills;
import com.embabel.agent.skills.script.ProcessSkillScriptExecutionEngine;
import com.embabel.agent.skills.support.LoadedSkill;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

// SkillFilter.WITHOUT_SCRIPTS is inert in this platform version — Skills never calls accept; the engine decides.
class ScriptSurfaceTest {

	// What a skill offers when nothing claims the language its scripts are in.
	private static final Set<String> READING_TOOLS = Set.of("activate", "listResources", "readResource");

	@TempDir
	Path tmp;

	@Test
	void theTwoSurfacesDifferByTheScriptToolAndNothingElse() throws IOException {
		AgentSpecSkills spec = AgentSpecSkills.at(scriptBearingSpec(), "surface",
				ProcessSkillScriptExecutionEngine.confinedTo(this.tmp.toString()));

		assertThat(names(executing(spec))).as("the surface a step meant to run scripts is given")
			.contains("counter_count");
		assertThat(names(reading(spec))).as("the surface that offers the skill without its scripts")
			.containsExactlyInAnyOrderElementsOf(READING_TOOLS);
		assertThat(skillNames(reading(spec))).as("the same skills, not a thinner spec")
			.isEqualTo(skillNames(executing(spec)));
		assertThat(referenceName(reading(spec))).as("one reference name, so one wire prefix for one skill")
			.isEqualTo(referenceName(executing(spec)));
		assertThat(reading(spec)).as("and two objects, since the difference is what they offer")
			.isNotSameAs(executing(spec));
	}

	@Test
	void aSkillCarryingNoScriptOffersNoScriptToolOnEitherSurface() throws IOException {
		AgentSpecSkills spec = AgentSpecSkills.at(scriptlessSpec(), "surface",
				ProcessSkillScriptExecutionEngine.confinedTo(this.tmp.toString()));

		assertThat(skillNames(executing(spec))).as("the fixture loaded").containsExactly("counter");
		assertThat(executing(spec).getSkills().get(0).hasScripts()).as("and carries no script").isFalse();
		assertThat(names(executing(spec))).containsExactlyInAnyOrderElementsOf(READING_TOOLS);
		assertThat(names(reading(spec))).containsExactlyInAnyOrderElementsOf(READING_TOOLS);
	}

	@Test
	void withNoEngineSelectedThereIsNoSecondSurfaceToChoose() throws IOException {
		AgentSpecSkills spec = AgentSpecSkills.at(scriptBearingSpec(), "surface");

		assertThat(reading(spec)).as("nothing was ever offered, so nothing was split off").isSameAs(executing(spec));
		assertThat(names(reading(spec))).containsExactlyInAnyOrderElementsOf(READING_TOOLS);
	}

	private static Skills executing(AgentSpecSkills spec) {
		return (Skills) spec.carried().values().iterator().next();
	}

	private static Skills reading(AgentSpecSkills spec) {
		return (Skills) spec.scriptFree().values().iterator().next();
	}

	private Path scriptBearingSpec() throws IOException {
		Path skill = spec().resolve("skills").resolve("counter");
		Files.createDirectories(skill.resolve("scripts"));
		Files.writeString(skill.resolve("SKILL.md"), "---\nname: counter\ndescription: Counts things\n---\n\n"
				+ "Run the counter over the paths you were given.\n");
		Files.writeString(skill.resolve("scripts").resolve("count.sh"), "echo 1\n");
		return spec();
	}

	// The same shape with the script left out.
	private Path scriptlessSpec() throws IOException {
		Path skill = spec().resolve("skills").resolve("counter");
		Files.createDirectories(skill);
		Files.writeString(skill.resolve("SKILL.md"),
				"---\nname: counter\ndescription: Counts things\n---\n\n" + "Read the paths you were given.\n");
		return spec();
	}

	// A child of the temp folder, so the shared folder above it does not exist.
	private Path spec() {
		return this.tmp.resolve("spec");
	}

	private static List<String> names(Skills skills) {
		return skills.tools().stream().map((tool) -> tool.getDefinition().getName()).toList();
	}

	private static List<String> skillNames(Skills skills) {
		return skills.getSkills().stream().map(LoadedSkill::getName).toList();
	}

	private static String referenceName(Skills skills) {
		return ((LlmReference) skills).getName();
	}

}
