/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.AgentsPack;
import org.iromu.embabel.smith.specformat.model.AgentsPackManifest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BuildResultFlowTest {

	@Test
	void aBuiltResultCarriesTheUnitItStoodBehind() {
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("pack", "1.0.0"), null, List.of(), List.of());
		AgentsPack agentsPack = new AgentsPack(new AgentsPackManifest("proc", "1.0.0", List.of()), List.of());

		BuildResult single = BuildResult.built("pack", 1.0, null, null, null).withBuiltSpec(spec);
		BuildResult multi = BuildResult.built("proc", 1.0, null, null, null).withBuiltAgentsPack(agentsPack);

		assertThat(single.builtSpec()).isSameAs(spec);
		assertThat(single.builtAgentsPack()).isNull();
		assertThat(multi.builtSpec()).isNull();
		assertThat(multi.builtAgentsPack()).isSameAs(agentsPack);
	}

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
