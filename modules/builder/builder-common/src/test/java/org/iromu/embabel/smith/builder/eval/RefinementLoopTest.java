/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.util.ArrayList;
import java.util.List;

import org.iromu.embabel.smith.builder.BuildObserver;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.GuardrailSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RefinementLoopTest {

	private static final String USER_INPUT = SampleAgentSpecs.USER_INPUT;

	private static final String BACKGROUND_MESSAGE = SampleAgentSpecs.BACKGROUND_MESSAGE;

	private static AgentSpec specWithPrompt(String prompt) {
		// The step declares UserInput, so its prompt has to name it: a prompt that names
		// no variable cannot reach the model, and the validator now rejects that.
		ActionStepSpec say = ActionStepSpec.action("say", "Say it", List.of(USER_INPUT), BACKGROUND_MESSAGE,
				"{{userInput.content}} " + prompt);
		GoalStepSpec goal = GoalStepSpec.exportedGoal("done", "A single-step spec", BACKGROUND_MESSAGE);
		return new AgentSpec(new AgentSpecManifest("test-spec", "1.0.0"), goal, List.of(say), List.of());
	}

	/**
	 * Invoker that fails while the terminal prompt carries the marker, otherwise passes.
	 */
	private static InvokerFactory markerInvoker() {
		return spec -> input -> spec.steps().get(0).prompt().contains("FAIL_MARKER") ? "still broken"
				: "correct output";
	}

	private static PromptRewriter markerRemover() {
		return (current, feedback) -> current.replace("FAIL_MARKER", "fixed");
	}

	@Test
	void passingEvalRetainsThePrompts() {
		RefinementLoop loop = new RefinementLoop(markerInvoker(), markerRemover(),
				List.of(new EvalTask("t", "in", "correct")), 1.0, 3);

		RefinementOutcome outcome = loop.refine(specWithPrompt("do the thing"));

		assertThat(outcome.passed()).isTrue();
		assertThat(outcome.refinementCount()).isZero();
		assertThat(outcome.spec().steps().get(0).prompt()).isEqualTo("{{userInput.content}} do the thing");
	}

	@Test
	void failingEvalRefinesThePrompt() {
		RefinementLoop loop = new RefinementLoop(markerInvoker(), markerRemover(),
				List.of(new EvalTask("t", "in", "correct")), 1.0, 3);

		RefinementOutcome outcome = loop.refine(specWithPrompt("FAIL_MARKER do the thing"));

		assertThat(outcome.passed()).isTrue();
		assertThat(outcome.refinementCount()).isEqualTo(1);
		assertThat(outcome.spec().steps().get(0).prompt()).isEqualTo("{{userInput.content}} fixed do the thing");
	}

	@Test
	void theBoundStopsTheLoop() {
		// The invoker always fails, so the loop rewrites until the bound is reached.
		InvokerFactory alwaysFails = spec -> input -> "still broken";
		RefinementLoop loop = new RefinementLoop(alwaysFails, markerRemover(),
				List.of(new EvalTask("t", "in", "correct")), 1.0, 2);

		RefinementOutcome outcome = loop.refine(specWithPrompt("FAIL_MARKER do the thing"));

		assertThat(outcome.passed()).isFalse();
		assertThat(outcome.refinementCount()).isEqualTo(2);
		assertThat(outcome.score()).isZero();
	}

	@Test
	void aRefinedSpecKeepsTheVersionItWasGiven() {
		// This refine is a prompt rewrite, not a release: it hands back the artifact it
		// was given, version included. Bumping belongs to the studio's improvement loop,
		// the only refinery that publishes (change: publish-keeps-versions, decision 2).
		RefinementLoop loop = new RefinementLoop(markerInvoker(), markerRemover(),
				List.of(new EvalTask("t", "in", "correct")), 1.0, 3);

		RefinementOutcome outcome = loop.refine(specWithPrompt("FAIL_MARKER do the thing"));

		assertThat(outcome.refinementCount()).isEqualTo(1);
		assertThat(outcome.spec().name()).isEqualTo("test-spec");
		assertThat(outcome.spec().version()).isEqualTo("1.0.0");
	}

	@Test
	void aBelowGateScoreDoesNotPass() {
		// Two tasks; the invoker passes only one, so the score is 0.5, below the gate of
		// 1.0.
		InvokerFactory halfPass = spec -> input -> "correct output";
		PromptRewriter noOp = (current, feedback) -> current;
		RefinementLoop loop = new RefinementLoop(halfPass, noOp,
				List.of(new EvalTask("pass", "A", "correct"), new EvalTask("fail", "B", "absent")), 1.0, 2);

		RefinementOutcome outcome = loop.refine(specWithPrompt("do the thing"));

		assertThat(outcome.passed()).isFalse();
		assertThat(outcome.score()).isEqualTo(0.5);
		assertThat(outcome.failingTasks()).containsExactly("fail");
	}

	@Test
	void theRewriteAnnouncesTheStepBeforeItRewrites() {
		List<String> timeline = new ArrayList<>();
		BuildObserver recording = new BuildObserver() {
			@Override
			public void stage(String stage, StageState state, long elapsedMillis) {
			}

			@Override
			public void event(String kind, String message) {
				timeline.add("event:" + message);
			}
		};
		PromptRewriter recordingRewriter = (current, feedback) -> {
			timeline.add("rewrite");
			return current.replace("FAIL_MARKER", "fixed");
		};
		RefinementLoop loop = new RefinementLoop(markerInvoker(), recordingRewriter,
				List.of(new EvalTask("t", "in", "correct")), 1.0, 3, null, recording);

		loop.refine(specWithPrompt("FAIL_MARKER do the thing"));

		// The studio pulses the step this names while its prompt streams, reading the
		// wording off
		// the stream — so the announcement must precede the rewrite it announces.
		int announced = -1;
		for (int i = 0; i < timeline.size(); i++) {
			if (timeline.get(i).contains("rewriting step 'say'")) {
				announced = i;
				break;
			}
		}
		assertThat(announced).isNotNegative();
		assertThat(announced).isLessThan(timeline.indexOf("rewrite"));
	}

	@Test
	void guardrailDeclarationsSurviveThePromptRewrite() {
		// The rewrite rebuilds the terminal step and the spec around it; the guardrail
		// declarations ride along with the rebuild.
		List<GuardrailSpec> agentRails = List
			.of(new GuardrailSpec("deterministic", "reply", "secrets", "sk-abc123", null, null, "CRITICAL"));
		List<GuardrailSpec> stepRails = List
			.of(new GuardrailSpec("model-based", "reply", "policy", null, "Check company policy.", null, "WARNING"));
		ActionStepSpec say = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "say", "Say it", List.of(USER_INPUT),
				BACKGROUND_MESSAGE, "{{userInput.content}} FAIL_MARKER do the thing", null, null, null, null, null,
				null, null, null, null, null, null, stepRails);
		GoalStepSpec goal = GoalStepSpec.exportedGoal("done", "A single-step spec", BACKGROUND_MESSAGE);
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("test-spec", "1.0.0"), goal, null, List.of(say), List.of(),
				List.of(), agentRails);

		RefinementLoop loop = new RefinementLoop(markerInvoker(), markerRemover(),
				List.of(new EvalTask("t", "in", "correct")), 1.0, 3);
		RefinementOutcome outcome = loop.refine(spec);

		assertThat(outcome.passed()).isTrue();
		assertThat(outcome.refinementCount()).isEqualTo(1);
		assertThat(outcome.spec().guardrails()).isEqualTo(agentRails);
		assertThat(outcome.spec().steps().get(0).guardrails()).isEqualTo(stepRails);
		assertThat(outcome.spec().steps().get(0).prompt()).isEqualTo("{{userInput.content}} fixed do the thing");
	}

}
