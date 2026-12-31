/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.graalpy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.skills.script.ScriptArtifact;
import com.embabel.agent.skills.script.ScriptExecutionResult;
import com.embabel.agent.skills.script.ScriptLanguage;
import com.embabel.agent.skills.script.SkillScript;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class GraalPySkillScriptExecutionEngineTest {

	private final GraalPySkillScriptExecutionEngine engine = new GraalPySkillScriptExecutionEngine();

	@BeforeAll
	static void warmTheInterpreter() {
		// The first GraalPy context in a JVM pays interpreter startup and stdlib
		// compilation, which on a loaded CI machine can outlast the default 5s budget
		// on its own — and a watchdog kill mid-compile leaves the next context to pay
		// again. Warm the runtime once on a patient engine so the tests measure the
		// script, not the JVM's first contact with GraalPy.
		GraalPySkillScriptExecutionEngine patient = new GraalPySkillScriptExecutionEngine(120_000L,
				GraalPySkillScriptExecutionEngine.DEFAULT_STATEMENT_LIMIT,
				GraalPySkillScriptExecutionEngine.DEFAULT_MAX_OUTPUT_CHARS,
				GraalPySkillScriptExecutionEngine.DEFAULT_MAX_SCRIPT_BYTES,
				Path.of(System.getProperty("java.io.tmpdir")));
		Path skillRoot = PySkillScriptFixtures.skillDir("warmup", "run.py", "print(1)");

		ScriptExecutionResult result = patient.execute(PySkillScriptFixtures.script(skillRoot, "warmup", "run.py"),
				List.of(), "", List.of());

		assertThat(result).isInstanceOf(ScriptExecutionResult.Success.class);
	}

	private ScriptExecutionResult run(String source) {
		Path skillRoot = PySkillScriptFixtures.skillDir("engine-case", "run.py", source);
		return this.engine.execute(PySkillScriptFixtures.script(skillRoot, "engine-case", "run.py"), List.of(), "",
				List.of());
	}

	private static String stdoutOf(ScriptExecutionResult result) {
		assertThat(result).isInstanceOf(ScriptExecutionResult.Success.class);
		return ((ScriptExecutionResult.Success) result).getStdout();
	}

	@Test
	void onlySupportsPython() {
		assertThat(this.engine.supportedLanguages()).containsExactly(ScriptLanguage.PYTHON);
	}

	@Test
	void runsAScriptAndCapturesPrintOutput() {
		ScriptExecutionResult result = run("print('total', 1 + 2)\nimport sys\nprint('a warning', file=sys.stderr)");

		assertThat(result).isInstanceOf(ScriptExecutionResult.Success.class);
		ScriptExecutionResult.Success success = (ScriptExecutionResult.Success) result;
		assertThat(success.getStdout()).isEqualTo("total 3\n");
		assertThat(success.getStderr()).isEqualTo("a warning\n");
		assertThat(success.getExitCode()).isZero();
		assertThat(success.getArtifacts()).isEmpty();
	}

	@Test
	void handsTheScriptItsArgsAndStdin() {
		Path skillRoot = PySkillScriptFixtures.skillDir("args-case", "run.py", """
				import sys
				print(",".join(sys.argv[1:]) + "|" + sys.stdin.read().strip())
				""");

		ScriptExecutionResult result = this.engine.execute(
				PySkillScriptFixtures.script(skillRoot, "args-case", "run.py"),
				List.of("--discount=10", "--approval=ana"), "hello", List.of());

		assertThat(stdoutOf(result)).isEqualTo("--discount=10,--approval=ana|hello\n");
	}

	@Test
	void reportsTheExitCodeFromSystemExit() {
		ScriptExecutionResult result = run("import sys\nprint('before')\nsys.exit(2)\nprint('unreachable')");

		assertThat(result).isInstanceOf(ScriptExecutionResult.Success.class);
		ScriptExecutionResult.Success success = (ScriptExecutionResult.Success) result;
		assertThat(success.getExitCode()).isEqualTo(2);
		// What the script printed before it exited still reached the caller; what came
		// after did not run.
		assertThat(success.getStdout()).isEqualTo("before\n");
	}

	@Test
	void reportsAGuestErrorAsANonZeroExitShapedFailureNotAStack() {
		ScriptExecutionResult result = run("print('partial')\nraise ValueError('bad invoice')");

		assertThat(result).isInstanceOf(ScriptExecutionResult.Failure.class);
		ScriptExecutionResult.Failure failure = (ScriptExecutionResult.Failure) result;
		assertThat(failure.getError()).contains("bad invoice");
		// The shape a CLI returns when a script raises: an exit code, not a trace.
		assertThat(failure.getExitCode()).isEqualTo(1);
		assertThat(failure.getTimedOut()).isFalse();
		// No Java stack into the loop: the message is the guest's own, and it carries no
		// frame of this module's.
		assertThat(failure.getError()).doesNotContain("org.iromu.embabel.smith").doesNotContain("\tat ");
	}

	@Test
	void reportsASyntaxErrorAsAFailure() {
		ScriptExecutionResult result = run("def = ;");

		assertThat(result).isInstanceOf(ScriptExecutionResult.Failure.class);
		assertThat(((ScriptExecutionResult.Failure) result).getError()).isNotBlank();
	}

	@Test
	void readsAFileStagedForTheRun(@TempDir Path tempDir) throws IOException {
		Path staged = tempDir.resolve("invoice.txt");
		Files.writeString(staged, "net=100", StandardCharsets.UTF_8);
		Path skillRoot = PySkillScriptFixtures.skillDir("read-case", "run.py", """
				import os
				from pathlib import Path
				root = Path(os.environ["INPUT_DIR"])
				names = sorted(p.name for p in root.iterdir() if p.is_file())
				print(",".join(names))
				print((root / "invoice.txt").read_text())
				""");

		ScriptExecutionResult result = this.engine
			.execute(PySkillScriptFixtures.script(skillRoot, "read-case", "run.py"), List.of(), "", List.of(staged));

		assertThat(stdoutOf(result)).isEqualTo("invoice.txt\nnet=100\n");
	}

	@Test
	void readsAFileOfTheSkillSOwnFolder() {
		Path skillRoot = PySkillScriptFixtures.skillDir("own-folder", "run.py",
				"print(open('references/tax.json').read())");
		try {
			Files.createDirectories(skillRoot.resolve("own-folder").resolve("references"));
			Files.writeString(skillRoot.resolve("own-folder").resolve("references").resolve("tax.json"),
					"{\"rate\":0.19}", StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}

		ScriptExecutionResult result = this.engine
			.execute(PySkillScriptFixtures.script(skillRoot, "own-folder", "run.py"), List.of(), "", List.of());

		assertThat(stdoutOf(result)).isEqualTo("{\"rate\":0.19}\n");
	}

	@Test
	void refusesAFileOutsideTheRoots() {
		ScriptExecutionResult result = run("print(open('/etc/passwd').read())");

		assertThat(result).isInstanceOf(ScriptExecutionResult.Failure.class);
		assertThat(((ScriptExecutionResult.Failure) result).getError()).isNotBlank();
	}

	@Test
	void writesOnlyIntoTheRunOutputDirAndReturnsItAsArtifacts(@TempDir Path tempDir) {
		GraalPySkillScriptExecutionEngine engine = new GraalPySkillScriptExecutionEngine(30_000L, 25_000_000L, 100_000,
				512_000L, tempDir);
		Path skillRoot = PySkillScriptFixtures.skillDir("write-case", "run.py",
				"import os\nfrom pathlib import Path\nout = Path(os.environ['OUTPUT_DIR'])\n"
						+ "(out / 'summary.csv').write_text('a,b\\n1,2\\n')\nprint('written')");

		ScriptExecutionResult result = engine.execute(PySkillScriptFixtures.script(skillRoot, "write-case", "run.py"),
				List.of(), "", List.of());

		assertThat(result).isInstanceOf(ScriptExecutionResult.Success.class);
		List<ScriptArtifact> artifacts = ((ScriptExecutionResult.Success) result).getArtifacts();
		assertThat(artifacts).hasSize(1);
		assertThat(artifacts.get(0).getName()).isEqualTo("summary.csv");
		assertThat(artifacts.get(0).getSizeBytes()).isEqualTo(8L);
	}

	@Test
	void capsRunawayOutputSoAScriptCannotFloodThePrompt() {
		GraalPySkillScriptExecutionEngine capped = new GraalPySkillScriptExecutionEngine(30_000L, 25_000_000L, 200,
				512_000L, Path.of(System.getProperty("java.io.tmpdir")));
		Path skillRoot = PySkillScriptFixtures.skillDir("flood", "run.py",
				"for i in range(5000):\n    print('x' * 80)");

		ScriptExecutionResult result = capped.execute(PySkillScriptFixtures.script(skillRoot, "flood", "run.py"),
				List.of(), "", List.of());

		assertThat(result).isInstanceOf(ScriptExecutionResult.Success.class);
		assertThat(((ScriptExecutionResult.Success) result).getStdout()).contains("output truncated at 200 chars");
	}

	@Test
	void killsASpinningScriptAtTheTimeLimit() {
		Path skillRoot = PySkillScriptFixtures.skillDir("spin", "run.py", "i = 0\nwhile True:\n    i = i + 1");
		// Wall-clock limit only: the statement limit is off, so the watchdog is what
		// stops
		// it. Removing that watchdog turns this test into a hang rather than a green run.
		GraalPySkillScriptExecutionEngine patient = new GraalPySkillScriptExecutionEngine(400L, 0L, 10_000, 100_000,
				Path.of(System.getProperty("java.io.tmpdir")));

		long started = System.nanoTime();
		ScriptExecutionResult result = patient.execute(PySkillScriptFixtures.script(skillRoot, "spin", "run.py"),
				List.of(), "", List.of());
		long tookMillis = (System.nanoTime() - started) / 1_000_000L;

		assertThat(result).isInstanceOf(ScriptExecutionResult.Failure.class);
		ScriptExecutionResult.Failure failure = (ScriptExecutionResult.Failure) result;
		assertThat(failure.getTimedOut()).isTrue();
		assertThat(failure.getError()).contains("time limit");
		assertThat(tookMillis).isBetween(300L, 10_000L);
	}

	@Test
	void stopsAScriptAtTheStatementLimitDeterministically() {
		Path skillRoot = PySkillScriptFixtures.skillDir("statements", "run.py", "i = 0\nwhile True:\n    i = i + 1");
		GraalPySkillScriptExecutionEngine bounded = new GraalPySkillScriptExecutionEngine(30_000L, 200_000L, 10_000,
				100_000, Path.of(System.getProperty("java.io.tmpdir")));

		ScriptExecutionResult first = bounded.execute(PySkillScriptFixtures.script(skillRoot, "statements", "run.py"),
				List.of(), "", List.of());
		ScriptExecutionResult second = bounded.execute(PySkillScriptFixtures.script(skillRoot, "statements", "run.py"),
				List.of(), "", List.of());

		assertThat(first).isInstanceOf(ScriptExecutionResult.Failure.class);
		String error = ((ScriptExecutionResult.Failure) first).getError();
		assertThat(error).contains("statement limit");
		// The bound is deterministic, not a race: the same script fails the same way
		// twice.
		assertThat(((ScriptExecutionResult.Failure) second).getError()).isEqualTo(error);
	}

	@Test
	void deniesAScriptInALanguageItDoesNotRun() {
		Path skillRoot = PySkillScriptFixtures.skillDir("js-case", "run.js", "console.log(1)");
		SkillScript javascript = new SkillScript("js-case", "run.js", ScriptLanguage.JAVASCRIPT,
				skillRoot.resolve("js-case"));

		ScriptExecutionResult result = this.engine.execute(javascript, List.of(), "", List.of());

		assertThat(result).isInstanceOf(ScriptExecutionResult.Denied.class);
		assertThat(((ScriptExecutionResult.Denied) result).getReason()).contains("Python only");
	}

	@Test
	void deniesAMissingScriptFile() {
		Path skillRoot = PySkillScriptFixtures.skillDir("missing", "present.py", "print(1)");

		ScriptExecutionResult result = this.engine
			.execute(PySkillScriptFixtures.script(skillRoot, "missing", "absent.py"), List.of(), "", List.of());

		assertThat(result).isInstanceOf(ScriptExecutionResult.Denied.class);
		assertThat(((ScriptExecutionResult.Denied) result).getReason()).contains("Script not found");
	}

	@Test
	void deniesAScriptOverTheSizeLimit() {
		Path skillRoot = PySkillScriptFixtures.skillDir("huge", "run.py", "print('" + "x".repeat(2_000) + "')");
		GraalPySkillScriptExecutionEngine tiny = new GraalPySkillScriptExecutionEngine(30_000L, 25_000_000L, 100_000,
				500L, Path.of(System.getProperty("java.io.tmpdir")));

		ScriptExecutionResult result = tiny.execute(PySkillScriptFixtures.script(skillRoot, "huge", "run.py"),
				List.of(), "", List.of());

		assertThat(result).isInstanceOf(ScriptExecutionResult.Denied.class);
		assertThat(((ScriptExecutionResult.Denied) result).getReason()).contains("byte limit");
	}

	@Test
	void deniesHostEnvironmentReadFromGuestCode() {
		// The guest's os.environ is its own and empty of the host's variables: PATH and
		// HOME must not leak in.
		ScriptExecutionResult result = run("import os\nprint('PATH' in os.environ, 'HOME' in os.environ)");

		assertThat(stdoutOf(result)).isEqualTo("False False\n");
	}

	@Test
	void deniesSpawningAProcessFromGuestCode(@TempDir Path tempDir) {
		Path marker = tempDir.resolve("spawned");
		ScriptExecutionResult result = run(
				"import subprocess\nsubprocess.run(['touch', '%s'])\nprint('should never print')".formatted(marker));

		assertThat(result).isInstanceOf(ScriptExecutionResult.Failure.class);
		assertThat(marker).doesNotExist();
	}

	@Test
	void deniesReachingAJavaClassFromGuestCode() {
		// GraalPy exposes no Java interop under the hardened set, so the import fails
		// rather than answering with a host class.
		ScriptExecutionResult result = run("import java.lang.Runtime");

		assertThat(result).isInstanceOf(ScriptExecutionResult.Failure.class);
	}

}
