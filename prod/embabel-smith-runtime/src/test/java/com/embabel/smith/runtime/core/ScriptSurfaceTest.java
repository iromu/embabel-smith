/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime.core;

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

/**
 * The two surfaces box 6.3 is about, and the platform fact that decides how they are
 * built. No model, no endpoint; an engine is constructed and never invoked, since the
 * question asked of each surface is what it offers, never what running a script would do.
 *
 * <p>
 * {@code SkillFilter.WITHOUT_SCRIPTS} is not the lever, though the change's design named
 * it: {@code Skills} stores the filter and never consults it — no class in the jar calls
 * {@code accept} — so applying it leaves {@code tools()} still listing the script tool.
 * What works is the engine: a {@code Skills} asks the engine it holds which languages it
 * claims, so the same container handed the platform's no-op engine yields a second
 * surface over the same skills. Only the tool list differs — a second reference name
 * would invent a second wire prefix for one skill, which the first case rules out.
 *
 * @author Ivan Rodriguez
 */
class ScriptSurfaceTest {

	// What a skill offers when nothing claims the language its scripts are in.
	private static final Set<String> READING_TOOLS = Set.of("activate", "listResources", "readResource");

	@TempDir
	Path tmp;

	@Test
	void theTwoSurfacesDifferByTheScriptToolAndNothingElse() throws IOException {
		PackSkills pack = PackSkills.at(scriptBearingPack(), "surface",
				ProcessSkillScriptExecutionEngine.confinedTo(this.tmp.toString()));

		assertThat(names(executing(pack))).as("the surface a step meant to run scripts is given")
			.contains("counter_count");
		assertThat(names(reading(pack))).as("the surface that offers the skill without its scripts")
			.containsExactlyInAnyOrderElementsOf(READING_TOOLS);
		assertThat(skillNames(reading(pack))).as("the same skills, not a thinner pack")
			.isEqualTo(skillNames(executing(pack)));
		assertThat(referenceName(reading(pack))).as("one reference name, so one wire prefix for one skill")
			.isEqualTo(referenceName(executing(pack)));
		assertThat(reading(pack)).as("and two objects, since the difference is what they offer")
			.isNotSameAs(executing(pack));
	}

	@Test
	void aSkillCarryingNoScriptOffersNoScriptToolOnEitherSurface() throws IOException {
		PackSkills pack = PackSkills.at(scriptlessPack(), "surface",
				ProcessSkillScriptExecutionEngine.confinedTo(this.tmp.toString()));

		assertThat(skillNames(executing(pack))).as("the fixture loaded").containsExactly("counter");
		assertThat(executing(pack).getSkills().get(0).hasScripts()).as("and carries no script").isFalse();
		assertThat(names(executing(pack))).containsExactlyInAnyOrderElementsOf(READING_TOOLS);
		assertThat(names(reading(pack))).containsExactlyInAnyOrderElementsOf(READING_TOOLS);
	}

	@Test
	void withNoEngineSelectedThereIsNoSecondSurfaceToChoose() throws IOException {
		PackSkills pack = PackSkills.at(scriptBearingPack(), "surface");

		assertThat(reading(pack)).as("nothing was ever offered, so nothing was split off").isSameAs(executing(pack));
		assertThat(names(reading(pack))).containsExactlyInAnyOrderElementsOf(READING_TOOLS);
	}

	private static Skills executing(PackSkills pack) {
		return (Skills) pack.carried().values().iterator().next();
	}

	private static Skills reading(PackSkills pack) {
		return (Skills) pack.scriptFree().values().iterator().next();
	}

	private Path scriptBearingPack() throws IOException {
		Path skill = pack().resolve("skills").resolve("counter");
		Files.createDirectories(skill.resolve("scripts"));
		Files.writeString(skill.resolve("SKILL.md"), "---\nname: counter\ndescription: Counts things\n---\n\n"
				+ "Run the counter over the paths you were given.\n");
		Files.writeString(skill.resolve("scripts").resolve("count.sh"), "echo 1\n");
		return pack();
	}

	// The same shape with the script left out.
	private Path scriptlessPack() throws IOException {
		Path skill = pack().resolve("skills").resolve("counter");
		Files.createDirectories(skill);
		Files.writeString(skill.resolve("SKILL.md"),
				"---\nname: counter\ndescription: Counts things\n---\n\n" + "Read the paths you were given.\n");
		return pack();
	}

	// A child of the temp folder, so the shared folder above it does not exist.
	private Path pack() {
		return this.tmp.resolve("pack");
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
