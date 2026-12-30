/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import java.util.List;

import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BH-19 regression: reordering a multi-agent specification rewrites the manifest's run
 * order without rebuilding the manifest, so the manifest's own process and version
 * survive the reorder.
 *
 * @author Ivan Rodriguez
 */
class MultiAgentSpecVersionPreservationTest {

	// The reorder used to delegate to the convenience constructor, which builds a fresh
	// manifest and resets a custom version to the 1.0.0 default.
	@Test
	void withAgentsKeepsTheManifestVersionAndProcess() {
		AgentSpec alpha = spec("alpha");
		AgentSpec beta = spec("beta");
		MultiAgentSpec original = new MultiAgentSpec(new MultiAgentSpecManifest("trading", "2.3.4",
				List.of(AgentSpecEntry.of("alpha"), AgentSpecEntry.of("beta"))), List.of(alpha, beta));

		MultiAgentSpec reordered = original.withAgents(List.of(beta, alpha));

		assertThat(reordered.version()).isEqualTo("2.3.4");
		assertThat(reordered.process()).isEqualTo("trading");
		assertThat(reordered.agents()).containsExactly(beta, alpha);
		assertThat(reordered.manifest().agents()).extracting(AgentSpecEntry::name).containsExactly("beta", "alpha");
	}

	// The reorder replaces only the agent-name list: a manifest field that was absent
	// stays absent rather than picking up the convenience constructor's default.
	@Test
	void withAgentsReplacesOnlyTheAgentNameList() {
		AgentSpec alpha = spec("alpha");
		MultiAgentSpec original = new MultiAgentSpec(
				new MultiAgentSpecManifest("trading", null, List.of(AgentSpecEntry.of("alpha"))), List.of(alpha));

		MultiAgentSpec reordered = original.withAgents(List.of(alpha));

		assertThat(reordered.version()).isNull();
		assertThat(reordered.process()).isEqualTo("trading");
	}

	private static AgentSpec spec(String name) {
		AgentSpec sample = SampleAgentSpecs.singleStep();
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"), sample.goal(), sample.steps(), sample.types());
	}

}
