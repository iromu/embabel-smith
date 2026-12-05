/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime;

import java.nio.file.Path;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.Budget;
import com.embabel.smith.runtime.core.TrustTier;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A live run the platform stops at a budget bound names the bound it met. The sentence
 * itself is pinned offline against made-up spend numbers, with a control leg under all
 * three limits; what only a live run shows is that a bound stops the plan rather than the
 * numbers merely crossing afterwards. Its control is
 * {@code LiveRunIntegrationTest.aCrossPackPlanSpansBothPacksInOrder}: same packs and goal
 * under default limits, and it finishes, so the action ceiling is the only thing that
 * changed. See docs/architecture/runtime.md §Run bounds.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest
@Tag("live")
@EnabledIfEnvironmentVariable(named = "OPENAI_CUSTOM_BASE_URL", matches = ".+")
class LiveRunEndedByABoundTest {

	@Autowired
	private AgentPlatform platform;

	@Test
	void aRunStoppedByItsActionBoundNamesTheBoundItMet(@TempDir Path tmp) throws Exception {
		Path library = TestPacks.library(tmp, "extract", "explain");
		// The bound under test is actions; the other two sit beyond what a two-step run
		// spends, so a
		// message naming a bound has to mean this one.
		AgentSpecRunService service = new AgentSpecRunService(this.platform, tmp.resolve("traces/runs.jsonl"), null,
				new Budget(1000.0, 1, 10_000_000));

		AgentSpecRunService.RunResult result = service.run("folder:" + library, "explainDone",
				"Explain how a coffee machine works", null, TrustTier.STANDARD);

		assertThat(result.success()).as("a plan needing two actions cannot finish on an allowance of one").isFalse();
		assertThat(result.error()).as("the failure names the bound rather than an empty status code")
			.contains("its action bound");
	}

}
