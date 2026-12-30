/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

// The multi-agent-spec gate checks hand-offs, not names, so the write's own containment is
// the only guard between a model-named process and the output directory.
class BuilderAgentWriteGuardTest {

	@Test
	void refusesAnMultiAgentSpecProcessThatWouldEscapeTheOutputDirectory(@TempDir Path dir) {
		BuilderAgent agent = new BuilderAgent(Map.of(), dir.toString());
		MultiAgentSpec escaping = new MultiAgentSpec("../evil", List.of(SampleAgentSpecs.explainer()));

		assertThatThrownBy(() -> agent.writeMultiAgentSpec(escaping)).isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("../evil");
	}

}
