/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.PropertyDef;
import org.iromu.embabel.smith.specformat.validation.MultiAgentSpecValidationResult;
import org.iromu.embabel.smith.specformat.validation.MultiAgentSpecValidator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MultiAgentSpecRepairTest {

	private final MultiAgentSpecValidator validator = new MultiAgentSpecValidator();

	@Test
	void aCycleAReorderCanBreakIsRepairedAndRevalidates() {
		// The model narrated the decision agent first, yet its input is the research
		// agent's output — the declared order asks research to run after what it feeds.
		MultiAgentSpec declared = process(
				agent("decision", "decision_goal", "FinalDecision",
						step("decide", List.of("MarketReport"), "FinalDecision")),
				agent("research", "research_goal", "MarketReport",
						step("analyze", List.of("UserInput"), "MarketReport")));
		MultiAgentSpecValidationResult found = this.validator.validate(declared);
		assertThat(found.hasCycle()).isTrue();

		MultiAgentSpecRepair.Result repaired = MultiAgentSpecRepair.repair(declared, found);

		assertThat(repaired.repaired()).isTrue();
		assertThat(repaired.attempts()).isLessThanOrEqualTo(MultiAgentSpecRepair.MAX_ATTEMPTS);
		assertThat(repaired.multiAgentSpec().agents()).extracting(AgentSpec::name)
			.containsExactly("research", "decision");
		assertThat(repaired.validation().isValid()).as(() -> repaired.validation().issues().toString()).isTrue();
	}

	@Test
	void aCycleNoOrderCanBreakLeavesTheProcessBlocked() {
		MultiAgentSpec mutual = process(
				agent("market", "market_goal", "MarketReport", step("analyze", List.of("UserInput"), "MarketReport"),
						step("refine", List.of("RiskReport"), "MarketReport")),
				agent("risk", "risk_goal", "RiskReport", step("assess", List.of("UserInput"), "RiskReport"),
						step("check", List.of("MarketReport"), "RiskReport")));
		MultiAgentSpecValidationResult found = this.validator.validate(mutual);
		assertThat(found.hasCycle()).isTrue();

		MultiAgentSpecRepair.Result repaired = MultiAgentSpecRepair.repair(mutual, found);

		assertThat(repaired.repaired()).isFalse();
		assertThat(repaired.attempts()).isZero();
		assertThat(repaired.validation().hasCycle()).isTrue();
		assertThat(repaired.validation().isValid()).isFalse();
	}

	@Test
	void aProcessWithoutACycleIsLeftAlone() {
		MultiAgentSpec sound = process(
				agent("research", "research_goal", "MarketReport",
						step("analyze", List.of("UserInput"), "MarketReport")),
				agent("decision", "decision_goal", "FinalDecision",
						step("decide", List.of("MarketReport"), "FinalDecision")));

		MultiAgentSpecRepair.Result repaired = MultiAgentSpecRepair.repair(sound, this.validator.validate(sound));

		assertThat(repaired.attempts()).isZero();
		assertThat(repaired.repaired()).isFalse();
		assertThat(repaired.multiAgentSpec()).isEqualTo(sound);
		assertThat(repaired.validation().isValid()).isTrue();
	}

	private static MultiAgentSpec process(AgentSpec... agents) {
		return new MultiAgentSpec("trading", List.of(agents));
	}

	private static AgentSpec agent(String name, String goalName, String goalOutput, ActionStepSpec... steps) {
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"),
				GoalStepSpec.exportedGoal(goalName, "desc", goalOutput), List.of(steps),
				List.of(new org.iromu.embabel.smith.specformat.model.DynamicTypeDef(goalOutput,
						"the " + goalOutput + " data",
						List.of(new org.iromu.embabel.smith.specformat.model.PropertyDef("content", "string",
								"the payload")),
						List.of(), true)));
	}

	private static ActionStepSpec step(String name, List<String> inputs, String output) {
		return ActionStepSpec.action(name, "desc", inputs, output, "prompt");
	}

}
