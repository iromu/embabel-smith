/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.builder;

import java.util.List;

import com.embabel.smith.builder.cli.BuildFlow;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A build report has to name the flow that produced it, so a run is attributable from
 * what it printed rather than from how it was launched. The stamp lives on the CLI, not
 * {@code BuildOptions}, so an unstamped result prints nothing rather than guessing.
 *
 * @author Ivan Rodriguez
 */
class BuildResultFlowTest {

	@Test
	void aBuiltResultNamesTheFlowThatBuiltIt() {
		BuildResult result = BuildResult.built("pack", 1.0, null, null, null).withFlow(BuildFlow.HARNESS);

		assertThat(result.flow()).isEqualTo(BuildFlow.HARNESS);
		assertThat(result.report()).contains("BUILD OK: pack").contains("flow:        harness");
	}

	@Test
	void aBlockedResultNamesTheFlowTooBecauseABlockedRunStillHasToBeAttributable() {
		BuildResult result = BuildResult.blocked("eval", "pack", List.of("below the score gate"), 0.4, null, null)
			.withFlow(BuildFlow.AGENTIC);

		assertThat(result.report()).contains("BUILD BLOCKED at eval (pack)")
			.contains("flow:        agentic")
			.contains("below the score gate");
	}

	@Test
	void aResultNobodyStampedSaysNothingAboutTheFlow() {
		assertThat(BuildResult.built("pack", 1.0, null, null, null).flow()).isNull();
		assertThat(BuildResult.built("pack", 1.0, null, null, null).report()).doesNotContain("flow:");
	}

	@Test
	void stampingOneResultLeavesAnotherAlone() {
		BuildResult plain = BuildResult.built("pack", 1.0, null, null, null);

		BuildResult harness = plain.withFlow(BuildFlow.HARNESS);

		assertThat(plain.flow()).isNull();
		assertThat(harness.flow()).isEqualTo(BuildFlow.HARNESS);
		assertThat(harness.isBuilt()).as("the rest of the result came across unchanged").isTrue();
		assertThat(harness.packName()).isEqualTo("pack");
	}

}
