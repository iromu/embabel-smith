/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.validation;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.AgentsPack;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests for the cross-agent gate: what makes an agents-pack sound, and the two
 * shapes of circular dependency — the one a reorder fixes and the one it cannot.
 *
 * @author Ivan Rodriguez
 */
class AgentsPackValidatorTest {

	private final AgentsPackValidator validator = new AgentsPackValidator();

	@Test
	void wellFormedPackIsValidAndSharesAType() {
		AgentsPack agentsPack = agentsPack("trading",
				agent("research", "research_goal", "MarketReport",
						step("analyze", List.of("UserInput"), "MarketReport")),
				agent("decision", "decision_goal", "FinalDecision",
						step("decide", List.of("MarketReport"), "FinalDecision")));

		AgentsPackValidationResult result = this.validator.validate(agentsPack);

		assertThat(result.isValid()).as(() -> result.issues().toString()).isTrue();
		assertThat(result.connected()).isTrue();
		assertThat(result.sharedTypes()).isEqualTo(1);
		assertThat(result.hasCycle()).isFalse();
	}

	@Test
	void declaredOrderThatContradictsTheDataFlowIsAReportedCycle() {
		// The model listed the decision agent first, but its input is the research
		// agent's output: the run order asks research to run after what it feeds.
		AgentsPack agentsPack = agentsPack("trading",
				agent("decision", "decision_goal", "FinalDecision",
						step("decide", List.of("MarketReport"), "FinalDecision")),
				agent("research", "research_goal", "MarketReport",
						step("analyze", List.of("UserInput"), "MarketReport")));

		AgentsPackValidationResult result = this.validator.validate(agentsPack);

		assertThat(result.hasCycle()).isTrue();
		assertThat(result.cycle()).containsExactly("decision", "research");
		assertThat(result.issues()).anyMatch((i) -> i.contains("Circular dependency"));
	}

	@Test
	void agentsThatConsumeEachOthersOutputsAreAReportedCycle() {
		AgentsPack agentsPack = agentsPack("pingpong",
				agent("market", "market_goal", "MarketReport", step("analyze", List.of("UserInput"), "MarketReport"),
						step("refine", List.of("RiskReport"), "MarketReport")),
				agent("risk", "risk_goal", "RiskReport", step("assess", List.of("UserInput"), "RiskReport"),
						step("check", List.of("MarketReport"), "RiskReport")));

		AgentsPackValidationResult result = this.validator.validate(agentsPack);

		assertThat(result.hasCycle()).isTrue();
		assertThat(result.isValid()).isFalse();
	}

	@Test
	void anAgentNothingFeedsIsFlagged() {
		AgentsPack agentsPack = agentsPack("trading",
				agent("research", "research_goal", "MarketReport",
						step("analyze", List.of("UserInput"), "MarketReport")),
				agent("orphan", "orphan_goal", "Other", step("produce", List.of("Mystery"), "Other")));

		AgentsPackValidationResult result = this.validator.validate(agentsPack);

		assertThat(result.isValid()).isFalse();
		assertThat(result.connected()).isFalse();
		assertThat(result.issues()).anyMatch((i) -> i.contains("'orphan' is not connected to the agents-pack"));
	}

	@Test
	void aStepInputNoAgentProducesIsFlagged() {
		AgentsPack agentsPack = agentsPack("broken",
				agent("solo", "solo_goal", "FinalDecision", step("decide", List.of("Mystery"), "FinalDecision")));

		AgentsPackValidationResult result = this.validator.validate(agentsPack);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issues()).anyMatch((i) -> i.contains("needs input 'Mystery', which no agent produces"));
	}

	@Test
	void aGoalItsAgentNeverProducesIsFlagged() {
		AgentsPack agentsPack = agentsPack("broken",
				agent("solo", "solo_goal", "FinalDecision", step("analyze", List.of("UserInput"), "MarketReport")));

		AgentsPackValidationResult result = this.validator.validate(agentsPack);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issues()).anyMatch((i) -> i.contains("is not produced by any of its own steps"));
	}

	@Test
	void twoAgentsExportingTheSameGoalNameAreFlagged() {
		AgentsPack agentsPack = agentsPack("dupe",
				agent("a1", "same_goal", "Out1", step("s1", List.of("UserInput"), "Out1")),
				agent("a2", "same_goal", "Out2", step("s2", List.of("Out1"), "Out2")));

		AgentsPackValidationResult result = this.validator.validate(agentsPack);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issues()).anyMatch((i) -> i.contains("exported by more than one agent"));
	}

	@Test
	void aFullyQualifiedUserInputStillCountsAsTheEntry() {
		AgentsPack agentsPack = agentsPack("fqn", agent("solo", "solo_goal", "FinalDecision",
				step("decide", List.of("com.embabel.agent.domain.io.UserInput"), "FinalDecision")));

		AgentsPackValidationResult result = this.validator.validate(agentsPack);

		assertThat(result.isValid()).as(() -> result.issues().toString()).isTrue();
	}

	@Test
	void aPackWithNoAgentsIsInvalid() {
		AgentsPackValidationResult result = this.validator.validate(new AgentsPack("empty", List.of()));

		assertThat(result.isValid()).isFalse();
		assertThat(result.issues()).containsExactly("The agents-pack has no agents.");
	}

	@Test
	void flagsAGoalOutputTheAgentsPackEntryNeverReaches() {
		AgentsPack agentsPack = agentsPack("trading", agent("solo", "solo_goal", "Unreachable",
				step("s1", List.of("UserInput"), "Mid"), step("s2", List.of("Missing"), "Unreachable")));

		AgentsPackValidationResult result = this.validator.validate(agentsPack);

		assertThat(result.issues()).anyMatch((i) -> i.contains("goal output 'Unreachable' is not reachable"));
	}

	@Test
	void countsATypeProducedOnlyByAStepAsProduced() {
		// The hand-off check and the shared count read the same production set from two
		// sides: an unfed input the pack never wires, and a type two agents reference.
		AgentsPack agentsPack = agentsPack("pipe",
				agent("first", "first_goal", "GoalOut", step("emit", List.of("UserInput"), "Mid"),
						step("wrap", List.of("Mid"), "GoalOut")),
				agent("second", "second_goal", "Final2", step("consume", List.of("Mid"), "Final"),
						step("goalStep", List.of("GoalOut"), "Final2")));

		AgentsPackValidationResult result = this.validator.validate(agentsPack);

		assertThat(result.isValid()).as(() -> result.issues().toString()).isTrue();
		assertThat(result.sharedTypes()).isEqualTo(2);
	}

	@Test
	void countsATypeOnlyAGoalProducesAsProduced() {
		// A goal output no step makes is still a type the agent hands on, so the next
		// agent's input of it is fed and the type counts as shared.
		AgentsPack agentsPack = agentsPack("pipe",
				agent("first", "first_goal", "GoalOut", step("emit", List.of("UserInput"), "Z")),
				agent("second", "second_goal", "Final", step("consume", List.of("GoalOut"), "Final")));

		AgentsPackValidationResult result = this.validator.validate(agentsPack);

		assertThat(result.issues()).noneMatch((i) -> i.contains("needs input 'GoalOut'"));
		assertThat(result.sharedTypes()).isEqualTo(1);
	}

	@Test
	void countsATypeProducedByAStepAndConsumedByASibling() {
		// Mid is produced by first's step and consumed by second, while first never
		// takes it as an input: only the production set puts it on first's referenced
		// set, which is the side the hand-off checks read their own copy of.
		AgentsPack agentsPack = agentsPack("pipe",
				agent("first", "first_goal", "GoalOut", step("emit", List.of("UserInput"), "Mid"),
						step("wrap", List.of("UserInput"), "GoalOut")),
				agent("second", "second_goal", "Final", step("consume", List.of("Mid"), "Final")));

		AgentsPackValidationResult result = this.validator.validate(agentsPack);

		assertThat(result.sharedTypes()).isEqualTo(1);
	}

	@Test
	void toleratesAnAgentWithNoGoalAtAll() {
		AgentsPack agentsPack = new AgentsPack("ghosts",
				List.of(new AgentSpec(new AgentSpecManifest("ghost", "1.0.0"), null, List.of(), List.of())));

		AgentsPackValidationResult result = this.validator.validate(agentsPack);

		assertThat(result.issues()).anyMatch((i) -> i.contains("has no exported goal"));
		assertThat(result.issues()).anyMatch((i) -> i.contains("has no action steps"));
	}

	@Test
	void toleratesAnAgentWithStepsButNoGoalAtAll() {
		// The steps make the check walk past the empty-steps exit, so the goal-output
		// checks would dereference the absent goal: the missing goal stands reported
		// once, and no goal-output issue may name it.
		AgentsPack agentsPack = new AgentsPack("ghosts", List.of(new AgentSpec(new AgentSpecManifest("ghost", "1.0.0"),
				null, List.of(step("analyze", List.of("UserInput"), "Out")), List.of())));

		AgentsPackValidationResult result = this.validator.validate(agentsPack);

		assertThat(result.issues()).anyMatch((i) -> i.contains("has no exported goal"));
		assertThat(result.issues()).noneMatch((i) -> i.contains("goal output"));
	}

	@Test
	void countsOnlyTypesOwnedByMoreThanOneAgent() {
		AgentsPack agentsPack = agentsPack("shared",
				agent("first", "first_goal", "Mid", step("emit", List.of("UserInput"), "Mid")),
				agent("second", "second_goal", "Final", step("consume", List.of("Mid"), "Final"),
						step("extra", List.of("Final"), "Extra")));

		AgentsPackValidationResult result = this.validator.validate(agentsPack);

		assertThat(result.sharedTypes()).isEqualTo(1);
	}

	private static AgentsPack agentsPack(String name, AgentSpec... agents) {
		return new AgentsPack(name, List.of(agents));
	}

	private static AgentSpec agent(String name, String goalName, String goalOutput, ActionStepSpec... steps) {
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"),
				GoalStepSpec.exportedGoal(goalName, "desc", goalOutput), List.of(steps), List.of());
	}

	private static ActionStepSpec step(String name, List<String> inputs, String output) {
		return ActionStepSpec.action(name, "desc", inputs, output, "prompt");
	}

}
