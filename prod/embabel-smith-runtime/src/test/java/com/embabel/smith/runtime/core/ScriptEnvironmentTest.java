/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime.core;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.skills.Skills;
import com.embabel.agent.skills.script.NoOpExecutionEngine;
import com.embabel.agent.skills.script.ProcessSkillScriptExecutionEngine;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The environment a skill script actually sees, measured by running one that prints its
 * own variable names. No model, no endpoint; the script prints names and nothing else.
 *
 * <p>
 * The two isolation cases are one script run twice against the same host, because the
 * platform's {@code SAFE_ENV_ALLOWLIST} is applied <em>only</em> to an engine built with
 * host inheritance switched off — and its own factories never do that
 * ({@code confinedTo(root)} passes a root and nothing else). So the platform default
 * hands a script the whole host environment, API keys among it, while this module's
 * {@code ScriptEngineConfig} names the private constructor that carries both the switch
 * and a confined root. One assertion each side of a difference that is real rather than
 * rhetorical.
 *
 * @author Ivan Rodriguez
 */
class ScriptEnvironmentTest {

	// A script call that asks for nothing: no arguments, no stdin, no input files.
	private static final String CALL_WITH_NOTHING = "{\"args\":[],\"stdin\":\"\",\"inputFiles\":[]}";

	// The engine writes these into every script's environment itself, after filtering.
	// Excluded from the
	// host comparison because they aren't host variables, and a shell that happened to
	// export one would turn
	// the first case below into a coin flip.
	private static final List<String> RUN_DIRECTORIES = List.of("INPUT_DIR", "OUTPUT_DIR");

	// Names the interpreter writes into its own environment as it starts, so they arrive
	// after the engine's
	// filter and would otherwise look like a leak. Measured, not assumed: the isolated
	// child's environment is
	// the allowlist plus RUN_DIRECTORIES plus exactly these.
	private static final Set<String> INTERPRETER_OWNED = Set.of("_", "PWD", "SHLVL", "OLDPWD");

	// Only needed because the selection is asked of the production mapping rather than of
	// an engine built by
	// hand; containers are irrelevant to what this test asserts.
	private static final ScriptEngineConfig.ContainerAvailability NO_CONTAINERS = new ScriptEngineConfig.ContainerAvailability() {

		@Override
		public boolean dockerAvailable() {
			return false;
		}

		@Override
		public boolean podmanAvailable() {
			return false;
		}

	};

	@TempDir
	Path tmp;

	@Test
	void theEngineThisModuleInstallsKeepsHostVariablesOutOfTheScript() throws IOException {
		Set<String> outsideTheSafeList = hostVariablesOutsideTheAllowlist();
		assertThat(outsideTheSafeList)
			.as("this JVM holds variables the allowlist would drop, so the claim below is not vacuous")
			.isNotEmpty();

		List<String> seen = environmentSeenBy(tool(skillsOf(scriptedPack(), engine()), "envprint_env"));

		assertThat(seen)
			.as("the script was given a working environment, not an emptied one — an interpreter"
					+ " still has to be findable")
			.contains("PATH");
		Set<String> whatMayArrive = new TreeSet<>(ProcessSkillScriptExecutionEngine.Companion.getSAFE_ENV_ALLOWLIST());
		whatMayArrive.addAll(RUN_DIRECTORIES);
		whatMayArrive.addAll(INTERPRETER_OWNED);
		assertThat(seen)
			.as("and the child's whole environment is that list, the two run directories and what"
					+ " the interpreter writes itself — nothing else")
			.isSubsetOf(whatMayArrive);
		assertThat(seen).as("stated as a refusal: none of this JVM's own variables is among them")
			.doesNotContainAnyElementsOf(outsideTheSafeList);
	}

	@Test
	void thePlatformsOwnDefaultEngineLeaksThoseSameVariables() throws IOException {
		Set<String> outsideTheSafeList = hostVariablesOutsideTheAllowlist();

		List<String> seen = environmentSeenBy(
				tool(skillsOf(scriptedPack(), ProcessSkillScriptExecutionEngine.confinedTo(this.tmp.toString())),
						"envprint_env"));

		assertThat(seen)
			.as("the engine the platform's own factory builds hands over every variable this JVM holds beyond"
					+ " the allowlist, which is the reason the case above exists rather than a rhetorical one")
			.containsAll(outsideTheSafeList);
	}

	@Test
	void theRunDirectoriesReachTheScriptAfterTheFilter() throws IOException {
		List<String> seen = environmentSeenBy(tool(skillsOf(scriptedPack(), engine()), "envprint_env"));

		assertThat(seen)
			.as("the engine writes these itself, after filtering, so withholding the host environment does not"
					+ " leave a script unable to find the folder it was given")
			.containsAll(RUN_DIRECTORIES);
	}

	@Test
	void theEngineBuiltWithInheritanceOffStillCarriesThePlatformsOwnTimeout() throws ReflectiveOperationException {
		Field timeout = ProcessSkillScriptExecutionEngine.class.getDeclaredField("timeout");
		timeout.setAccessible(true);

		assertThat(timeout.getLong(ProcessSkillScriptExecutionEngine.confinedTo(this.tmp.toString())))
			.as("the constructor takes the timeout as a raw value-class long, and this module passes the"
					+ " platform's own default rather than a number of its own; if this goes red the platform"
					+ " changed its default and every run's limit changed with it")
			.isEqualTo(ScriptEngineConfig.PLATFORM_DEFAULT_TIMEOUT);
	}

	@Test
	void theRunThatOffersScriptsSaysWhatTheyCanBeRead() throws IOException {
		PackSkills carried = PackSkills.at(scriptedPack(), "exec", engine());

		assertThat(carried.notes())
			.as("the line that says scripts run also names the list, so the sentence cannot be read as"
					+ " silence about the environment")
			.anyMatch((line) -> line.contains("script environment") && line.contains("PATH"));
	}

	@Test
	void aRunWithNoEngineSaysNothingAboutAnEnvironmentNothingReads() throws IOException {
		PackSkills carried = PackSkills.at(scriptedPack(), "exec", NoOpExecutionEngine.INSTANCE);

		assertThat(carried.notes()).as("the script state is still stated, withheld rather than absent")
			.anyMatch((line) -> line.contains("skill scripts") && line.contains("not executed"));
		assertThat(carried.notes()).as("and the environment is not, because no script runs to see it")
			.noneMatch((line) -> line.contains("script environment"));
	}

	@Test
	void theEnvironmentLineStatesTheBoundaryTheEngineWasBuiltWith() throws IOException {
		List<String> notes = PackSkills.at(scriptedPack(), "exec", engine()).notes();

		assertThat(notes)
			.as("the sentence a run prints about the environment says the allowlist reaches the child,"
					+ " which is what the installed engine does; it is the same claim the isolation"
					+ " assertion above makes by running a script")
			.anyMatch((line) -> line.contains("script environment") && line.contains("switched off"));
		assertThat(notes)
			.as("and it does not carry the sentence this module used to print, which said the opposite"
					+ " of the engine it ran — pinned out here because a run report can regress into it"
					+ " without any test failing otherwise")
			.noneMatch((line) -> line.contains("the host's in full") || line.contains("Java cannot ask for"));
	}

	private static Set<String> hostVariablesOutsideTheAllowlist() {
		Set<String> outside = new TreeSet<>(System.getenv().keySet());
		outside.removeAll(ProcessSkillScriptExecutionEngine.Companion.getSAFE_ENV_ALLOWLIST());
		outside.removeAll(RUN_DIRECTORIES);
		outside.removeAll(INTERPRETER_OWNED);
		return outside;
	}

	// Asked of the production mapping rather than assumed, so this asserts what the
	// switch actually installs.
	private SkillScriptExecutionEngine engine() {
		return ScriptEngineConfig.choose(ScriptEngineConfig.PROCESS, this.tmp.toString(), NO_CONTAINERS, Set.of());
	}

	private static List<String> environmentSeenBy(Tool tool) {
		Tool.Result answer = tool.call(CALL_WITH_NOTHING);
		assertThat(answer).as("printing an environment answers rather than failing the step")
			.isInstanceOf(Tool.Result.Text.class);
		String content = ((Tool.Result.Text) answer).getContent();
		assertThat(content).as("and the script ran").contains("exit code 0");
		return Arrays.stream(content.split("\\R"))
			.map(String::trim)
			.filter((line) -> line.matches("[A-Za-z_][A-Za-z0-9_]*"))
			.toList();
	}

	private static Skills skillsOf(Path pack, SkillScriptExecutionEngine scriptEngine) {
		PackSkills carried = PackSkills.at(pack, "exec", scriptEngine);
		return (Skills) carried.carried().values().iterator().next();
	}

	private Path scriptedPack() throws IOException {
		Path skill = this.tmp.resolve("pack").resolve("skills").resolve("envprint");
		Path scripts = skill.resolve("scripts");
		Files.createDirectories(scripts);
		Files.writeString(skill.resolve("SKILL.md"), "---\nname: envprint\ndescription: Prints its environment\n---\n\n"
				+ "Call the script and quote what it printed.\n");
		Path file = scripts.resolve("env.sh");
		Files.writeString(file, "#!/bin/bash\nenv | sed 's/=.*//' | sort\n");
		file.toFile().setExecutable(true);
		return this.tmp.resolve("pack");
	}

	private static Tool tool(Skills skills, String name) {
		Optional<Tool> found = skills.tools()
			.stream()
			.filter((candidate) -> candidate.getDefinition().getName().equals(name))
			.findFirst();
		assertThat(found).as("offered tools were " + toolNames(skills)).isPresent();
		return found.get();
	}

	private static List<String> toolNames(Skills skills) {
		return skills.tools().stream().map((tool) -> tool.getDefinition().getName()).toList();
	}

}
