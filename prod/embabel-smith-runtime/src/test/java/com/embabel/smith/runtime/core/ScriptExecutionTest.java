/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime.core;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.skills.Skills;
import com.embabel.agent.skills.script.ProcessSkillScriptExecutionEngine;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a script tool answers when called, asserted against {@code Skills.tools()} rather
 * than the engine underneath — those {@link Tool} objects expose the same
 * {@code call(String)} entry point a model's tool call reaches, so these are the outcomes
 * a step actually sees. No model, no endpoint; scripts execute confined to a temporary
 * folder and only echo, print to stderr, and exit.
 *
 * <p>
 * Two platform facts here are measured, not assumed. An input path outside the root is
 * refused against the per-call staging directory, not the run root the engine was
 * confined to, so the refusal names a root narrower than the confinement. And a script
 * that prints too much is <i>not</i> truncated on this platform version — megabytes come
 * back whole with no cap and no marker — so truncation-with-the-truncation-stated would
 * need a wrapper of our own.
 *
 * @author Ivan Rodriguez
 */
class ScriptExecutionTest {

	// A script call that asks for nothing: no arguments, no stdin, no input files.
	private static final String CALL_WITH_NOTHING = "{\"args\":[],\"stdin\":\"\",\"inputFiles\":[]}";

	@TempDir
	Path tmp;

	@Test
	void aScriptThatExitsNonZeroAnswersRatherThanFailingTheRun() throws IOException {
		Tool fail = tool(skillsOf(scriptedPack()), "counter_fail");

		assertThat(fail.getDefinition().getDescription()).as("the callable says which file it runs")
			.contains("fail.sh");

		Tool.Result answer = fail.call(CALL_WITH_NOTHING);

		assertThat(answer).as("a non-zero exit is an answer, not a failure of the step")
			.isInstanceOf(Tool.Result.Text.class);
		assertThat(((Tool.Result.Text) answer).getContent()).as("and the status is in what the step is given")
			.contains("exit code 3");
		assertThat(((Tool.Result.Text) answer).getContent()).as("and so is what the script wrote to standard error")
			.contains("nothing to show");
	}

	@Test
	void anInputOutsideTheRootIsRefusedNamingThePathAndTheRoot() throws IOException {
		Tool ok = tool(skillsOf(scriptedPack()), "counter_ok");

		Tool.Result refusal = ok.call("{\"args\":[],\"stdin\":\"\",\"inputFiles\":[\"/etc/hostname\"]}");

		assertThat(refusal).isInstanceOf(Tool.Result.Error.class);
		String message = ((Tool.Result.Error) refusal).getMessage();
		assertThat(message).as("the refusal names what it would not read").contains("/etc/hostname");
		assertThat(message).as("and the root it measured that against").contains("root=").contains("skill-artifacts");
	}

	@Test
	void aScriptThatOutlivesTheEnginesLimitIsStoppedAndSaysItTimedOut() throws IOException {
		Path pack = scriptedPack();
		script(this.tmp.resolve("pack/skills/counter/scripts"), "slow.sh", "sleep 20\necho never\n");
		ScriptCallLog calls = new ScriptCallLog();
		Tool slow = tool(
				skillsOf(pack, new RecordingScriptExecutionEngine(engineTimingOutAfter(Duration.ofSeconds(1)), calls)),
				"counter_slow");

		long started = System.nanoTime();
		Tool.Result answer = slow.call(CALL_WITH_NOTHING);
		long secondsRun = Duration.ofNanos(System.nanoTime() - started).toSeconds();

		assertThat(answer).as("a stopped script is an error the step survives, not a step that failed")
			.isInstanceOf(Tool.Result.Error.class);
		assertThat(((Tool.Result.Error) answer).getMessage()).as("and the error says the reason was the limit")
			.contains("timed out");
		assertThat(secondsRun).as("it was stopped rather than run out: the script sleeps twenty seconds")
			.isLessThan(10);
		assertThat(calls.lines()).as("the call record says the same thing, so a timeout is not a plain exit code")
			.singleElement()
			.satisfies((line) -> assertThat(line).contains("counter_slow").contains("timed out"));
	}

	@Test
	void theCallableIsNamedFromTheScriptFileWithoutSanitization() throws IOException {
		Skills skills = skillsOf(scriptedPack());

		assertThat(toolNames(skills)).as("the file name survives into the callable, hyphen and all")
			.contains("counter_count-things", "counter_ok");
		assertThat(toolNames(skills)).as("and the underscored spelling is not offered alongside it")
			.doesNotContain("counter_count_things");
		Tool hyphenated = tool(skills, "counter_count-things");
		assertThat(hyphenated.getDefinition().getDescription())
			.as("the same line says which file it came from, so the wire name stays traceable")
			.contains("count-things.sh");
		assertThat(hyphenated.call(CALL_WITH_NOTHING)).as("so the name a model is offered is the name that answers")
			.isInstanceOf(Tool.Result.Text.class);
	}

	private Skills skillsOf(Path pack) {
		return skillsOf(pack, ProcessSkillScriptExecutionEngine.confinedTo(this.tmp.toString()));
	}

	private static Skills skillsOf(Path pack, SkillScriptExecutionEngine engine) {
		PackSkills carried = PackSkills.at(pack, "exec", engine);
		return (Skills) carried.carried().values().iterator().next();
	}

	// The timeout is reached by reflection because the leading Duration makes the deeper
	// constructor forms
	// synthetic (confinedTo's own comment says so). The argument is the encoded value,
	// not nanoseconds: the
	// encoding shifts left by one, which is why an engine handed raw nanoseconds stops at
	// half the limit its
	// message names. Languages, interpreters and staging stay at their defaults.
	private static SkillScriptExecutionEngine engineTimingOutAfter(Duration timeout) {
		try {
			Constructor<?> limit = ProcessSkillScriptExecutionEngine.class.getDeclaredConstructor(long.class);
			limit.setAccessible(true);
			return (ProcessSkillScriptExecutionEngine) limit.newInstance(timeout.toNanos() << 1);
		}
		catch (ReflectiveOperationException ex) {
			throw new IllegalStateException("the engine's timeout is no longer reachable the way this test reads it, "
					+ "so the timeout case needs the thirty-second default instead", ex);
		}
	}

	// One skill, three scripts: one that answers, one that fails, one with a hyphen in
	// its name.
	private Path scriptedPack() throws IOException {
		Path skill = this.tmp.resolve("pack").resolve("skills").resolve("counter");
		Path scripts = skill.resolve("scripts");
		Files.createDirectories(scripts);
		Files.writeString(skill.resolve("SKILL.md"), "---\nname: counter\ndescription: Counts things\n---\n\n"
				+ "Run a script over the paths you were given and quote what it printed.\n");
		script(scripts, "ok.sh", "echo fine\n");
		script(scripts, "fail.sh", "echo nothing to show >&2\nexit 3\n");
		script(scripts, "count-things.sh", "echo counted\n");
		return this.tmp.resolve("pack");
	}

	// The file name is what the callable is built from, so it stays executable here.
	private static void script(Path scripts, String name, String body) throws IOException {
		Path file = scripts.resolve(name);
		Files.writeString(file, "#!/bin/bash\n" + body);
		file.toFile().setExecutable(true);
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
