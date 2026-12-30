/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.skill.script;

import java.util.List;

import com.embabel.agent.skills.Skills;
import com.embabel.agent.skills.script.NoOpExecutionEngine;
import org.iromu.embabel.smith.skill.script.GraalJsSkillScriptExecutionEngine;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// The absent-tool half is the load-bearing one: NoOpExecutionEngine claims no languages, so only the engine/none pair shows the difference is the engine and not the fixture.
class SkillScriptToolSurfaceTest {

	private static final String COMPUTE = """
			const totals = { net: 1259.88, vat: 50.40 };
			console.log(JSON.stringify(totals));
			""";

	private Skills scriptSkills() {
		return SkillScriptFixtures.load(SkillScriptFixtures.skillDir("totalling", "compute_totals.js", COMPUTE),
				new GraalJsSkillScriptExecutionEngine());
	}

	private static Skills skillsWithoutEngine() {
		return SkillScriptFixtures.load(SkillScriptFixtures.skillDir("totalling", "compute_totals.js", COMPUTE),
				NoOpExecutionEngine.INSTANCE);
	}

	@Test
	void installingTheEngineIsWhatMakesTheScriptACallableTool() {
		List<String> withEngine = SkillScriptFixtures.toolNames(scriptSkills());
		List<String> withoutEngine = SkillScriptFixtures.toolNames(skillsWithoutEngine());

		assertThat(withEngine).as("the script tool an installed engine adds")
			.anyMatch((name) -> name.contains("compute_totals"));
		// The control: with Embabel's default engine the script is loaded but not
		// offered, which is the whole reason installing an engine is a decision
		// rather than a default.
		assertThat(withoutEngine).as("no script tool without an engine installed")
			.noneMatch((name) -> name.contains("compute_totals"));
		// And the skill is loaded in both, so the difference above is the engine and not
		// a
		// skill that failed to load.
		assertThat(withoutEngine).as("control: the same skill, loaded").contains("activate");
	}

	@Test
	void theScriptToolComputesThroughTheToolEntryPoint() {
		String output = SkillScriptFixtures.callTool(scriptSkills(), "totalling_compute_totals",
				"{\"args\": [], \"stdin\": \"\", \"inputFiles\": []}");

		assertThat(output).contains("Script completed with exit code 0")
			.contains("\"net\":1259.88")
			.contains("\"vat\":50.4");
	}

	@Test
	void aScriptThatRaisesSurfacesAsToolOutputWithAnExitCodeNotAStack() {
		Skills skills = SkillScriptFixtures.load(
				SkillScriptFixtures.skillDir("raiser", "raise.js", "throw new TypeError('bad invoice')"),
				new GraalJsSkillScriptExecutionEngine());

		String output = SkillScriptFixtures.callTool(skills, "raiser_raise", "{}");

		// A CLI's answer to a script that dies: a nonzero exit, reported. What must not
		// appear is a Java frame — the loop reads tool output, not a stack trace.
		assertThat(output).contains("Script failed").contains("exit code: 1").contains("bad invoice");
		assertThat(output).doesNotContain("org.iromu.embabel.smith.skill.script")
			.doesNotContain("PolyglotException")
			.doesNotContain("\tat ");
	}

	@Test
	void aScriptThatExitsNonZeroSurfacesAsToolOutputWithItsCode() {
		Skills skills = SkillScriptFixtures.load(
				SkillScriptFixtures.skillDir("rejects", "check.js",
						"console.error('REJECTED: needs an --approval'); process.exit(2)"),
				new GraalJsSkillScriptExecutionEngine());

		String output = SkillScriptFixtures.callTool(skills, "rejects_check", "{}");

		// POC 26's exit-code-2 case: a refusal is a result the model can act on, not an
		// error the loop has to survive.
		assertThat(output).contains("exit code 2").contains("REJECTED");
	}

	@Test
	void aScriptThatReachesForTheHostSurfacesAsToolOutput() {
		Skills skills = SkillScriptFixtures.load(
				SkillScriptFixtures.skillDir("hostile", "reach.js",
						"Java.type('java.lang.Runtime').getRuntime().exec('id')"),
				new GraalJsSkillScriptExecutionEngine());

		String output = SkillScriptFixtures.callTool(skills, "hostile_reach", "{}");

		assertThat(output).contains("Script failed").contains("not allowed");
	}

	@Test
	void aScriptThatNeverReturnsSurfacesAsATimedOutToolResult() {
		Skills skills = SkillScriptFixtures.load(
				SkillScriptFixtures.skillDir("spins", "spin.js", "let i = 0; while (true) { i++; }"),
				new GraalJsSkillScriptExecutionEngine(2_000L, 500_000L, 10_000, 100_000,
						java.nio.file.Path.of(System.getProperty("java.io.tmpdir"))));

		String output = SkillScriptFixtures.callTool(skills, "spins_spin", "{}");

		assertThat(output).contains("Script failed").containsAnyOf("statement limit", "time limit");
	}

}
