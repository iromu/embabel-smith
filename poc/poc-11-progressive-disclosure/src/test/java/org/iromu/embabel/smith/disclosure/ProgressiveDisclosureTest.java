/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.disclosure;

import java.util.List;

import org.iromu.embabel.smith.common.model.ActionStepSpec;
import org.iromu.embabel.smith.common.model.AgentSpec;
import org.iromu.embabel.smith.common.model.AgentSpecManifest;
import org.iromu.embabel.smith.common.model.GoalStepSpec;
import org.iromu.embabel.smith.common.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline proof of the progressive-disclosure claim (POC 11): the plan context is bounded
 * and independent of the bundled reference size, while an eager (inlined) prompt grows
 * with it.
 */
class ProgressiveDisclosureTest {

	private final ProgressiveDisclosureRunner runner = new ProgressiveDisclosureRunner();

	private AgentSpec pack() {
		ActionStepSpec step = new ActionStepSpec("action", "answer", "answer from the guide",
				List.of(SampleAgentSpecs.USER_INPUT), SampleAgentSpecs.BACKGROUND_MESSAGE,
				"Answer using the guide. Question: {{userInput.content}}", null, null, null, null, null, null,
				List.of());
		return new AgentSpec(new AgentSpecManifest("reference-heavy", "1.0.0"),
				GoalStepSpec.exportedGoal("domainAnswer", "answered", SampleAgentSpecs.BACKGROUND_MESSAGE),
				List.of(step), List.of());
	}

	@Test
	void thePlanContextIsIndependentOfTheReferenceSize() {
		AgentSpec pack = pack();
		int small = runner.measure(pack, "a tiny reference").planContextChars();
		int large = runner.measure(pack, "x".repeat(50_000)).planContextChars();
		assertThat(small).isEqualTo(large);
	}

	@Test
	void theEagerPromptGrowsWithTheReferenceButProgressiveDoesNot() {
		AgentSpec pack = pack();
		ProgressiveDisclosureRunner.ContextCost small = runner.measure(pack, "ref");
		ProgressiveDisclosureRunner.ContextCost large = runner.measure(pack, "r".repeat(50_000));

		assertThat(large.eagerPromptChars()).isGreaterThan(small.eagerPromptChars());
		assertThat(large.progressivePromptChars()).isEqualTo(small.progressivePromptChars());
	}

	@Test
	void theEagerToProgressiveRatioGrowsWithTheReference() {
		AgentSpec pack = pack();
		double smallRatio = runner.measure(pack, "ref").eagerToProgressiveRatio();
		double largeRatio = runner.measure(pack, "r".repeat(50_000)).eagerToProgressiveRatio();
		assertThat(largeRatio).isGreaterThan(smallRatio);
	}

}
