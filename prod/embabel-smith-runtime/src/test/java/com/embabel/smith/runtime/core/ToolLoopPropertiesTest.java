/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.api.tool.config.ToolLoopConfiguration;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.Budget;
import com.embabel.smith.runtime.TestPacks;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The two tool-loop bounds a step executes under, reached the way a deployment reaches
 * them: through the platform's own settings bean, which this module never declares and
 * whose existence is therefore worth an assertion of its own.
 *
 * <p>
 * <b>Why this is a separate boot.</b> The runtime's own {@code application.yml} states
 * both numbers, and it states them as the platform's defaults — so a test that boots
 * nothing but that file cannot tell "the property is live" from "the constant happens to
 * agree". This class boots with both properties moved off those defaults, which is the
 * only offline way to show that the numbers the posture line prints travel from a
 * property, through the platform's bean, into the line — rather than being recited.
 *
 * <p>
 * The distinction it exists to keep honest is one that cost this project a wrong claim
 * once: {@code embabel.agent.platform.toolloop.max-iterations} is a real property on a
 * real bean that this boot really creates, and on 1.5.4 no code reads the field it binds,
 * because the loop takes its ceiling from {@code LlmInteraction} instead. A property that
 * binds is not a property that works, and the only defence against confusing the two is
 * asserting the binding in a boot where the value is visibly not the default.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(properties = { "OPENAI_CUSTOM_API_KEY=test", "OPENAI_CUSTOM_MODELS=test-model",
		"embabel.models.default-llm=test-model" })
@TestPropertySource(properties = { "embabel.agent.platform.toolloop.max-iterations=7",
		"embabel.agent.platform.toolloop.tool-not-found.max-retries=1" })
class ToolLoopPropertiesTest {

	@TempDir
	Path tmp;

	@Autowired
	private AgentPlatform platform;

	@Autowired
	private ToolLoopConfiguration toolLoop;

	@Test
	void theTwoPropertiesLandOnTheBeanThisBootAlreadyHad() {
		assertThat(this.toolLoop)
			.as("the platform enables this bean itself, so a plain boot of this module has"
					+ " the settings the run's posture line reports, with no wiring added here")
			.isNotNull();
		assertThat(this.toolLoop.getMaxIterations())
			.as("the ceiling as the settings spell it: bound, and visibly not the platform's default")
			.isEqualTo(7);
		assertThat(this.toolLoop.getToolNotFound().getMaxRetries())
			.as("the retry count is the bound number too, and this one the loop does read")
			.isEqualTo(1);
		assertThat(RunPosture.toolLoop(this.toolLoop))
			.as("and the posture's own reading of the bean names the right two fields of it, which is the"
					+ " difference between reporting the ceiling and reporting the retry count twice")
			.isEqualTo(new RunPosture.ToolLoop(7, 1));
	}

	@Test
	void thePostureLineCarriesWhatTheBeanSaysRatherThanWhatTheDefaultsSay() throws IOException {
		List<String> lines = RunPosture.lines(ingest(), TrustTier.STANDARD, Budget.DEFAULT,
				RunPosture.configured(new MockEnvironment(), this.toolLoop));

		assertThat(lines)
			.anyMatch((line) -> line.contains("stops at 7") && line.contains("gets 1 correction")
					&& line.contains(RunPosture.TOOL_NOT_FOUND_RETRIES_PROPERTY)
					&& line.contains(RunPosture.TOOL_LOOP_CEILING_PROPERTY))
			.as("the numbers printed are the ones this boot's properties produced, so a deployment that moves"
					+ " one sees the moved number on its own run's line");
	}

	private IngestedSource ingest() throws IOException {
		return new RuntimeCore(this.platform).ingest(TestPacks.resolve(TestPacks.library(this.tmp, "unreachable")));
	}

}
