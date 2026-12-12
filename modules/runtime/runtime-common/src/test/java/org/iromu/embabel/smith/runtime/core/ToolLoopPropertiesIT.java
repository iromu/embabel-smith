/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.api.tool.config.ToolLoopConfiguration;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.Budget;
import org.iromu.embabel.smith.runtime.TestPacks;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = { "OPENAI_CUSTOM_API_KEY=test", "OPENAI_CUSTOM_MODELS=test-model",
		"embabel.models.default-llm=test-model" })
@TestPropertySource(properties = { "embabel.agent.platform.toolloop.max-iterations=7",
		"embabel.agent.platform.toolloop.tool-not-found.max-retries=1" })
class ToolLoopPropertiesIT {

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
