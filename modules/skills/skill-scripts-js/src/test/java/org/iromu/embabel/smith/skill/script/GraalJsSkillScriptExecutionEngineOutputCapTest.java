/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.script;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.skills.script.ScriptExecutionResult;
import com.embabel.agent.skills.script.ScriptLanguage;
import com.embabel.agent.skills.script.SkillScript;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The documented cap is on the combined captured stdout plus stderr, so both streams draw
 * from one budget.
 *
 * @author Ivan Rodriguez
 */
class GraalJsSkillScriptExecutionEngineOutputCapTest {

	@TempDir
	Path tmp;

	@Test
	void theCombinedBudgetBoundsBothStreamsTogether() {
		var budget = new GraalJsSkillScriptExecutionEngine.OutputBudget(100);
		var stdout = new GraalJsSkillScriptExecutionEngine.CappedOutputStream(budget);
		var stderr = new GraalJsSkillScriptExecutionEngine.CappedOutputStream(budget);

		stdout.write("o".repeat(80).getBytes(StandardCharsets.UTF_8), 0, 80);
		stderr.write("e".repeat(80).getBytes(StandardCharsets.UTF_8), 0, 80);

		assertThat(payloadOf(stdout)).as("stdout keeps its share of the shared budget").hasSize(80);
		assertThat(payloadOf(stderr)).as("stderr keeps only what the budget had left").hasSize(20);
		assertThat(payloadOf(stdout).length() + payloadOf(stderr).length())
			.as("the combined retained payload never exceeds the cap")
			.isEqualTo(100);
		assertThat(stdout.text()).as("stdout fit entirely in the budget, so it carries no marker")
			.isEqualTo("o".repeat(80));
		assertThat(stderr.text()).endsWith("output truncated at 100 chars]");
	}

	@Test
	void aStreamUnderTheCombinedBudgetKeepsEverythingWithoutAMarker() {
		var budget = new GraalJsSkillScriptExecutionEngine.OutputBudget(100);
		var stdout = new GraalJsSkillScriptExecutionEngine.CappedOutputStream(budget);
		var stderr = new GraalJsSkillScriptExecutionEngine.CappedOutputStream(budget);

		stdout.write("o".repeat(60).getBytes(StandardCharsets.UTF_8), 0, 60);
		stderr.write("e".repeat(30).getBytes(StandardCharsets.UTF_8), 0, 30);

		assertThat(stdout.text()).isEqualTo("o".repeat(60));
		assertThat(stderr.text()).isEqualTo("e".repeat(30));
	}

	@Test
	void concurrentStreamsCannotOverfillTheSharedBudget() throws InterruptedException {
		var budget = new GraalJsSkillScriptExecutionEngine.OutputBudget(200);
		var stdout = new GraalJsSkillScriptExecutionEngine.CappedOutputStream(budget);
		var stderr = new GraalJsSkillScriptExecutionEngine.CappedOutputStream(budget);
		byte[] flood = "x".repeat(10_000).getBytes(StandardCharsets.UTF_8);
		Thread toStdout = new Thread(() -> stdout.write(flood, 0, flood.length));
		Thread toStderr = new Thread(() -> stderr.write(flood, 0, flood.length));

		toStdout.start();
		toStderr.start();
		toStdout.join();
		toStderr.join();

		assertThat(payloadOf(stdout).length() + payloadOf(stderr).length())
			.as("the budget is claimed atomically, so the threads cannot both overfill it")
			.isEqualTo(200);
	}

	@Test
	void stdoutAndstderrTogetherStayWithinTheDocumentedCombinedCap() throws IOException {
		int cap = 200;
		// The subject is the output cap, not the timeout: GraalJS cold start under the
		// gate's
		// -T 1C load can push a script past the 5s production default on a 4-core runner.
		GraalJsSkillScriptExecutionEngine capped = new GraalJsSkillScriptExecutionEngine(30_000L,
				GraalJsSkillScriptExecutionEngine.DEFAULT_STATEMENT_LIMIT, cap,
				GraalJsSkillScriptExecutionEngine.DEFAULT_MAX_SCRIPT_BYTES, this.tmp);
		Path skill = this.tmp.resolve("skills").resolve("combined-flood");
		Files.createDirectories(skill.resolve("scripts"));
		Files.writeString(skill.resolve("scripts").resolve("flood.js"),
				"console.log('o'.repeat(300));\nconsole.error('e'.repeat(300));", StandardCharsets.UTF_8);
		SkillScript script = new SkillScript("combined-flood", "flood.js", ScriptLanguage.JAVASCRIPT, skill);

		ScriptExecutionResult result = capped.execute(script, List.of(), "", List.of());

		assertThat(result).isInstanceOf(ScriptExecutionResult.Success.class);
		ScriptExecutionResult.Success success = (ScriptExecutionResult.Success) result;
		assertThat(payloadOf(success.getStdout()).length() + payloadOf(success.getStderr()).length())
			.as("the combined retained payload never exceeds the cap on either stream")
			.isLessThanOrEqualTo(cap);
		assertThat(success.getStdout()).contains("output truncated at " + cap + " chars");
		assertThat(success.getStderr()).contains("output truncated at " + cap + " chars");
	}

	private static String payloadOf(GraalJsSkillScriptExecutionEngine.CappedOutputStream stream) {
		return payloadOf(stream.text());
	}

	private static String payloadOf(String text) {
		int marker = text.indexOf("\n... [output truncated");
		return (marker >= 0) ? text.substring(0, marker) : text;
	}

}
