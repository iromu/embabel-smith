/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.skills.Skills;
import com.embabel.agent.skills.script.ProcessSkillScriptExecutionEngine;
import com.embabel.agent.skills.script.ScriptExecutionResult;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class ScriptOutputCapTest {

	/**
	 * A script call that asks for nothing.
	 */
	private static final String CALL_WITH_NOTHING = "{\"args\":[],\"stdin\":\"\",\"inputFiles\":[]}";

	@TempDir
	Path tmp;

	@Test
	void aRunawayPrinterIsCutDownAndTheCutIsStated() throws IOException {
		Tool big = tool(skillsOf(new RecordingScriptExecutionEngine(engine(), new ScriptCallLog(), 200)),
				"counter_big");

		Tool.Result answer = big.call(CALL_WITH_NOTHING);

		assertThat(answer).as("a printer that runs on is still an answer the step survives")
			.isInstanceOf(Tool.Result.Text.class);
		String given = ((Tool.Result.Text) answer).getContent();
		assertThat(given).as("the beginning of what it printed is there").contains("headmarker");
		assertThat(given).as("the part past the ceiling is not").doesNotContain("tailmarker");
		assertThat(given).as("and the text says that a cut happened, in the output itself")
			.contains("output truncated")
			.contains("characters printed");
	}

	@Test
	void outputUnderTheCeilingPassesWholeAndSaysNothingAboutATruncation() throws IOException {
		Tool small = tool(skillsOf(new RecordingScriptExecutionEngine(engine(), new ScriptCallLog(),
				RecordingScriptExecutionEngine.DEFAULT_OUTPUT_CAP)), "counter_small");

		String given = ((Tool.Result.Text) small.call(CALL_WITH_NOTHING)).getContent();

		assertThat(given).as("the whole of it, both ends").contains("headmarker").contains("tailmarker");
		assertThat(given).as("and no sentence about a cut, because there was none").doesNotContain("truncated");
	}

	@Test
	void theRewriteRouteTheCeilingNeedsIsThereInThePlatformItWasWrittenAgainst() {
		List<Method> shapes = List.of(ScriptExecutionResult.Success.class.getDeclaredMethods())
			.stream()
			.filter((candidate) -> candidate.getReturnType().equals(ScriptExecutionResult.Success.class))
			.filter((candidate) -> java.util.Arrays.equals(candidate.getParameterTypes(),
					new Class<?>[] { String.class, String.class, int.class, long.class, List.class }))
			.toList();

		assertThat(shapes)
			.as("a public copy taking (stdout, stderr, exit, duration, artifacts) is what lets a"
					+ " ceiling be applied at all; if this goes red the platform renamed it and every run is"
					+ " silently uncapped")
			.hasSize(1);
	}

	@Test
	void aCeilingThatCannotBeAppliedHandsOverTheWholeOutputAndSaysSo() throws IOException {
		ScriptCallLog calls = new ScriptCallLog();
		RecordingScriptExecutionEngine unwritable = new RecordingScriptExecutionEngine(engine(), calls, 200,
				(succeeded, cap) -> null);

		String given = ((Tool.Result.Text) tool(skillsOf(unwritable), "counter_big").call(CALL_WITH_NOTHING))
			.getContent();

		assertThat(given).as("the call still answers, with everything in it")
			.contains("headmarker")
			.contains("tailmarker");
		assertThat(given).as("and the text is not made to claim a cut that did not happen").doesNotContain("truncated");
		assertThat(calls.lines()).as("the run says the ceiling was not applied, rather than promising it silently")
			.anyMatch((line) -> line.contains("ceiling was not applied") && line.contains("characters"));
	}

	@Test
	void theRunNamesTheCeilingItIsActuallyRunning() throws IOException {
		assertThat(notesWith(new RecordingScriptExecutionEngine(engine(), new ScriptCallLog(), 777)))
			.as("the line that says scripts are offered also names the number behind the cut, so a run whose"
					+ " scripts never print enough to be truncated still states the ceiling in force")
			.anyMatch((line) -> line.contains("skill scripts") && line.contains("script output cap: 777"));
	}

	@Test
	void aCeilingSwitchedOffSaysSoRatherThanNamingANumber() throws IOException {
		assertThat(notesWith(new RecordingScriptExecutionEngine(engine(), new ScriptCallLog(), 0)))
			.as("zero means nothing is cut, and a line quoting a number would report a ceiling that" + " cannot fire")
			.anyMatch((line) -> line.contains("script output cap: none"));
	}

	@Test
	void anEngineThatWasNeverWrappedSaysNothingAboutACeiling() throws IOException {
		assertThat(notesWith(engine()))
			.as("the control: no recorder, no ceiling claim — which is what an unwrapped engine looks"
					+ " like, so the clause above is not a constant")
			.noneMatch((line) -> line.contains("script output cap"));
	}

	/**
	 * The engine the switch would have selected for this run.
	 * @return a process engine confined to the temporary root
	 */
	private SkillScriptExecutionEngine engine() {
		return ProcessSkillScriptExecutionEngine.confinedTo(this.tmp.toString());
	}

	private List<String> notesWith(SkillScriptExecutionEngine engine) throws IOException {
		specWithScripts();
		return AgentSpecSkills.at(this.tmp.resolve("spec"), "cap", engine).notes();
	}

	private Skills skillsOf(SkillScriptExecutionEngine engine) throws IOException {
		specWithScripts();
		AgentSpecSkills carried = AgentSpecSkills.at(this.tmp.resolve("spec"), "cap", engine);
		return (Skills) carried.carried().values().iterator().next();
	}

	private static Tool tool(Skills skills, String name) {
		Optional<Tool> found = skills.tools()
			.stream()
			.filter((candidate) -> candidate.getDefinition().getName().equals(name))
			.findFirst();
		assertThat(found)
			.as("offered tools were " + skills.tools().stream().map((tool) -> tool.getDefinition().getName()).toList())
			.isPresent();
		return found.get();
	}

	private void specWithScripts() throws IOException {
		Path skill = this.tmp.resolve("spec").resolve("skills").resolve("counter");
		Path scripts = skill.resolve("scripts");
		Files.createDirectories(scripts);
		Files.writeString(skill.resolve("SKILL.md"), "---\nname: counter\ndescription: Prints things\n---\n\n"
				+ "Run a script and quote what it printed.\n");
		StringBuilder run_on = new StringBuilder("#!/bin/bash\necho headmarker\n");
		for (int line = 0; line < 600; line++) {
			run_on.append("printf 'padding padding padding padding padding\\n'\n");
		}
		run_on.append("echo tailmarker\n");
		script(scripts, "big.sh", run_on.toString());
		script(scripts, "small.sh", "#!/bin/bash\necho headmarker\necho tailmarker\n");
		Files.createDirectories(this.tmp.resolve("spec/steps"));
		Files.writeString(this.tmp.resolve("spec/manifest.yml"), "name: cap\nversion: 0.1.0\n");
	}

	private static void script(Path scripts, String name, String body) throws IOException {
		Path file = scripts.resolve(name);
		Files.writeString(file, body);
		file.toFile().setExecutable(true);
	}

}
