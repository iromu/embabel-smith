/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.validation;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests for the cross-agent gate: what makes a multi-agent specification sound,
 * and the two shapes of circular dependency — the one a reorder fixes and the one it
 * cannot.
 *
 * @author Ivan Rodriguez
 */
class MultiAgentSpecValidatorTest {

	private final MultiAgentSpecValidator validator = new MultiAgentSpecValidator();

	@Test
	void wellFormedSpecIsValidAndSharesAType() {
		MultiAgentSpec multiAgentSpec = multiAgentSpec("trading",
				agent("research", "research_goal", "MarketReport",
						step("analyze", List.of("UserInput"), "MarketReport")),
				agent("decision", "decision_goal", "FinalDecision",
						step("decide", List.of("MarketReport"), "FinalDecision")));

		MultiAgentSpecValidationResult result = this.validator.validate(multiAgentSpec);

		assertThat(result.isValid()).as(() -> result.issues().toString()).isTrue();
		assertThat(result.connected()).isTrue();
		assertThat(result.sharedTypes()).isEqualTo(1);
		assertThat(result.hasCycle()).isFalse();
	}

	@Test
	void declaredOrderThatContradictsTheDataFlowIsAReportedCycle() {
		// The model listed the decision agent first, but its input is the research
		// agent's output: the run order asks research to run after what it feeds.
		MultiAgentSpec multiAgentSpec = multiAgentSpec("trading",
				agent("decision", "decision_goal", "FinalDecision",
						step("decide", List.of("MarketReport"), "FinalDecision")),
				agent("research", "research_goal", "MarketReport",
						step("analyze", List.of("UserInput"), "MarketReport")));

		MultiAgentSpecValidationResult result = this.validator.validate(multiAgentSpec);

		assertThat(result.hasCycle()).isTrue();
		assertThat(result.cycle()).containsExactly("decision", "research");
		assertThat(result.issues()).anyMatch((i) -> i.contains("Circular dependency"));
	}

	@Test
	void agentsThatConsumeEachOthersOutputsAreAReportedCycle() {
		MultiAgentSpec multiAgentSpec = multiAgentSpec("pingpong",
				agent("market", "market_goal", "MarketReport", step("analyze", List.of("UserInput"), "MarketReport"),
						step("refine", List.of("RiskReport"), "MarketReport")),
				agent("risk", "risk_goal", "RiskReport", step("assess", List.of("UserInput"), "RiskReport"),
						step("check", List.of("MarketReport"), "RiskReport")));

		MultiAgentSpecValidationResult result = this.validator.validate(multiAgentSpec);

		assertThat(result.hasCycle()).isTrue();
		assertThat(result.isValid()).isFalse();
	}

	@Test
	void anAgentNothingFeedsIsFlagged() {
		MultiAgentSpec multiAgentSpec = multiAgentSpec("trading",
				agent("research", "research_goal", "MarketReport",
						step("analyze", List.of("UserInput"), "MarketReport")),
				agent("orphan", "orphan_goal", "Other", step("produce", List.of("Mystery"), "Other")));

		MultiAgentSpecValidationResult result = this.validator.validate(multiAgentSpec);

		assertThat(result.isValid()).isFalse();
		assertThat(result.connected()).isFalse();
		assertThat(result.issues()).anyMatch((i) -> i.contains("'orphan' is not connected to the multi-agent-spec"));
	}

	@Test
	void aStepInputNoAgentProducesIsFlagged() {
		MultiAgentSpec multiAgentSpec = multiAgentSpec("broken",
				agent("solo", "solo_goal", "FinalDecision", step("decide", List.of("Mystery"), "FinalDecision")));

		MultiAgentSpecValidationResult result = this.validator.validate(multiAgentSpec);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issues()).anyMatch((i) -> i.contains("needs input 'Mystery', which no agent produces"));
	}

	@Test
	void aGoalItsAgentNeverProducesIsFlagged() {
		MultiAgentSpec multiAgentSpec = multiAgentSpec("broken",
				agent("solo", "solo_goal", "FinalDecision", step("analyze", List.of("UserInput"), "MarketReport")));

		MultiAgentSpecValidationResult result = this.validator.validate(multiAgentSpec);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issues()).anyMatch((i) -> i.contains("is not produced by any of its own steps"));
	}

	@Test
	void twoAgentsExportingTheSameGoalNameAreFlagged() {
		MultiAgentSpec multiAgentSpec = multiAgentSpec("dupe",
				agent("a1", "same_goal", "Out1", step("s1", List.of("UserInput"), "Out1")),
				agent("a2", "same_goal", "Out2", step("s2", List.of("Out1"), "Out2")));

		MultiAgentSpecValidationResult result = this.validator.validate(multiAgentSpec);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issues()).anyMatch((i) -> i.contains("exported by more than one agent"));
	}

	@Test
	void aFullyQualifiedUserInputStillCountsAsTheEntry() {
		MultiAgentSpec multiAgentSpec = multiAgentSpec("fqn", agent("solo", "solo_goal", "FinalDecision",
				step("decide", List.of("com.embabel.agent.domain.io.UserInput"), "FinalDecision")));

		MultiAgentSpecValidationResult result = this.validator.validate(multiAgentSpec);

		assertThat(result.isValid()).as(() -> result.issues().toString()).isTrue();
	}

	@Test
	void aSpecWithNoAgentsIsInvalid() {
		MultiAgentSpecValidationResult result = this.validator.validate(new MultiAgentSpec("empty", List.of()));

		assertThat(result.isValid()).isFalse();
		assertThat(result.issues()).containsExactly("The multi-agent-spec has no agents.");
	}

	@Test
	void flagsAGoalOutputTheMultiAgentSpecEntryNeverReaches() {
		MultiAgentSpec multiAgentSpec = multiAgentSpec("trading", agent("solo", "solo_goal", "Unreachable",
				step("s1", List.of("UserInput"), "Mid"), step("s2", List.of("Missing"), "Unreachable")));

		MultiAgentSpecValidationResult result = this.validator.validate(multiAgentSpec);

		assertThat(result.issues()).anyMatch((i) -> i.contains("goal output 'Unreachable' is not reachable"));
	}

	@Test
	void aZeroInputStepSeedsTheFlowItProduces() {
		// A step declaring no inputs requires nothing and produces its output
		// unconditionally — AgentSpecValidator's documented posture validates such steps,
		// so the spec fixpoint must admit them: the seed agent's goal is reachable from
		// the entry, and the agent consuming its output is connected.
		MultiAgentSpec multiAgentSpec = multiAgentSpec("bootstrap",
				agent("seed", "seed_goal", "Seed", step("source", List.of(), "Seed")),
				agent("grow", "grow_goal", "Result", step("consume", List.of("Seed"), "Result")));

		MultiAgentSpecValidationResult result = this.validator.validate(multiAgentSpec);

		assertThat(result.isValid()).as(() -> result.issues().toString()).isTrue();
		assertThat(result.connected()).isTrue();
	}

	@Test
	void countsATypeProducedOnlyByAStepAsProduced() {
		// The hand-off check and the shared count read the same production set from two
		// sides: an unfed input the spec never wires, and a type two agents reference.
		MultiAgentSpec multiAgentSpec = multiAgentSpec("pipe",
				agent("first", "first_goal", "GoalOut", step("emit", List.of("UserInput"), "Mid"),
						step("wrap", List.of("Mid"), "GoalOut")),
				agent("second", "second_goal", "Final2", step("consume", List.of("Mid"), "Final"),
						step("goalStep", List.of("GoalOut"), "Final2")));

		MultiAgentSpecValidationResult result = this.validator.validate(multiAgentSpec);

		assertThat(result.isValid()).as(() -> result.issues().toString()).isTrue();
		assertThat(result.sharedTypes()).isEqualTo(2);
	}

	@Test
	void countsATypeOnlyAGoalProducesAsProduced() {
		// A goal output no step makes is still a type the agent hands on, so the next
		// agent's input of it is fed and the type counts as shared.
		MultiAgentSpec multiAgentSpec = multiAgentSpec("pipe",
				agent("first", "first_goal", "GoalOut", step("emit", List.of("UserInput"), "Z")),
				agent("second", "second_goal", "Final", step("consume", List.of("GoalOut"), "Final")));

		MultiAgentSpecValidationResult result = this.validator.validate(multiAgentSpec);

		assertThat(result.issues()).noneMatch((i) -> i.contains("needs input 'GoalOut'"));
		assertThat(result.sharedTypes()).isEqualTo(1);
	}

	@Test
	void countsATypeProducedByAStepAndConsumedByASibling() {
		// Mid is produced by first's step and consumed by second, while first never
		// takes it as an input: only the production set puts it on first's referenced
		// set, which is the side the hand-off checks read their own copy of.
		MultiAgentSpec multiAgentSpec = multiAgentSpec("pipe",
				agent("first", "first_goal", "GoalOut", step("emit", List.of("UserInput"), "Mid"),
						step("wrap", List.of("UserInput"), "GoalOut")),
				agent("second", "second_goal", "Final", step("consume", List.of("Mid"), "Final")));

		MultiAgentSpecValidationResult result = this.validator.validate(multiAgentSpec);

		assertThat(result.sharedTypes()).isEqualTo(1);
	}

	@Test
	void toleratesAnAgentWithNoGoalAtAll() {
		MultiAgentSpec multiAgentSpec = new MultiAgentSpec("ghosts",
				List.of(new AgentSpec(new AgentSpecManifest("ghost", "1.0.0"), null, List.of(), List.of())));

		MultiAgentSpecValidationResult result = this.validator.validate(multiAgentSpec);

		assertThat(result.issues()).anyMatch((i) -> i.contains("has no exported goal"));
		assertThat(result.issues()).anyMatch((i) -> i.contains("has no action steps"));
	}

	@Test
	void toleratesAnAgentWithStepsButNoGoalAtAll() {
		// The steps make the check walk past the empty-steps exit, so the goal-output
		// checks would dereference the absent goal: the missing goal stands reported
		// once, and no goal-output issue may name it.
		MultiAgentSpec multiAgentSpec = new MultiAgentSpec("ghosts",
				List.of(new AgentSpec(new AgentSpecManifest("ghost", "1.0.0"), null,
						List.of(step("analyze", List.of("UserInput"), "Out")), List.of())));

		MultiAgentSpecValidationResult result = this.validator.validate(multiAgentSpec);

		assertThat(result.issues()).anyMatch((i) -> i.contains("has no exported goal"));
		assertThat(result.issues()).noneMatch((i) -> i.contains("goal output"));
	}

	@Test
	void countsOnlyTypesOwnedByMoreThanOneAgent() {
		MultiAgentSpec multiAgentSpec = multiAgentSpec("shared",
				agent("first", "first_goal", "Mid", step("emit", List.of("UserInput"), "Mid")),
				agent("second", "second_goal", "Final", step("consume", List.of("Mid"), "Final"),
						step("extra", List.of("Final"), "Extra")));

		MultiAgentSpecValidationResult result = this.validator.validate(multiAgentSpec);

		assertThat(result.sharedTypes()).isEqualTo(1);
	}

	private static MultiAgentSpec multiAgentSpec(String name, AgentSpec... agents) {
		return new MultiAgentSpec(name, List.of(agents));
	}

	private static AgentSpec agent(String name, String goalName, String goalOutput, ActionStepSpec... steps) {
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"),
				GoalStepSpec.exportedGoal(goalName, "desc", goalOutput), List.of(steps), List.of());
	}

	private static ActionStepSpec step(String name, List<String> inputs, String output) {
		return ActionStepSpec.action(name, "desc", inputs, output, "prompt");
	}

}
