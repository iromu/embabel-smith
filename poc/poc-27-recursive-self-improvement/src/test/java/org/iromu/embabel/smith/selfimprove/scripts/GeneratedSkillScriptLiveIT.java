/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.scripts;

import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.api.common.Ai;
import com.embabel.agent.skills.script.ScriptExecutionResult;
import org.iromu.embabel.smith.builder.core.AiSpecPromptCaller;
import org.iromu.embabel.smith.selfimprove.SelfImproveApp;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("live")
@EnabledIfEnvironmentVariable(named = "OPENAI_CUSTOM_BASE_URL", matches = ".+")
class GeneratedSkillScriptLiveIT {

	@TempDir
	static Path workDir;

	private static ConfigurableApplicationContext context;

	private static StepSkillGenerator.Generated skill;

	private static SkillCredit.Ledger ledger;

	@BeforeAll
	static void generateOneSkillFromOneStep() {
		context = new SpringApplicationBuilder(SelfImproveApp.class).web(WebApplicationType.NONE)
			.bannerMode(Banner.Mode.OFF)
			.run();
		Ai ai = context.getBean(Ai.class);
		skill = new StepSkillGenerator(new AiSpecPromptCaller(ai)).generate(ScriptFixtures.AGENT, ScriptFixtures.STEP,
				workDir);
		ledger = new SkillCredit(ScriptFixtures.ENGINE).run(skill, "draft: a compiled spec that names every stage");
		System.out.println("poc-27 6.2: generated skill '" + skill.skillName() + "' carrying " + skill.scriptFiles()
				+ "; credit ledger says " + ledger.creditedSkills() + " / withheld " + ledger.withheld());
	}

	@AfterAll
	static void stopTheEndpoint() {
		if (context != null) {
			context.close();
		}
	}

	@Test
	void theLiveGeneratedSkillClearsTheFrontmatterGateAndCarriesAJavaScript() {
		assertThat(skill.frontmatterIssues()).as(() -> skill.skillName() + " -> " + skill.frontmatterIssues())
			.isEmpty();
		assertThat(skill.scriptFiles()).as(() -> "scripts/ of " + skill.skillDir()).isNotEmpty();
		assertThat(skill.scriptFiles()).allMatch((name) -> name.endsWith(".js"));
		assertThat(skill.skillDir().getFileName().toString()).isEqualTo(skill.skillName());
	}

	@Test
	void theLiveGeneratedScriptIsAcceptedByTheEngine() {
		ScriptExecutionResult result = ScriptFixtures.ENGINE.execute(skill.script(skill.scriptFileName()), List.of(),
				"draft: a compiled spec that names every stage", List.of());

		// Denied is the engine refusing to run the file at all — not JavaScript, not on
		// disk, too large. That is the one outcome no generated script is allowed to
		// produce, because it means the candidate wrote something the interpreter will
		// never execute.
		assertThat(result).isNotInstanceOf(ScriptExecutionResult.Denied.class);
		// And the run that reached the ledger was a run, not a sandbox refusal: POC 26's
		// hardening is still the one in force on this path.
		assertThat(ledger.withheld()).allMatch((outcome) -> !outcome.diagnostic().contains("not allowed")
				&& !outcome.diagnostic().contains("was not staged"));
	}

}
