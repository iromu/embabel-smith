/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.FormStepSpec;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.LlmSpec;
import org.iromu.embabel.smith.specformat.model.SubagentSpec;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSpecNormalizerTest {

	private static final AgentSpecManifest MANIFEST = new AgentSpecManifest("tiny", "1.0.0");

	private static AgentSpec specWith(GoalStepSpec goal, List<ActionStepSpec> steps, List<FormStepSpec> formSteps) {
		return new AgentSpec(MANIFEST, goal, null, steps, formSteps, List.of());
	}

	@Nested
	class TheGeneratedKeysSurvive {

		@Test
		void formStepsAreNotDropped() {
			AgentSpec pack = specWith(GoalStepSpec.exportedGoal("done", "the deliverable", "SetpointApproval"),
					List.of(),
					List.of(FormStepSpec.form("approve", "Approve", "Approve the setpoints", "SetpointApproval")));

			assertThat(AgentSpecNormalizer.normalize(pack).formSteps()).hasSize(1);
		}

		@Test
		void compositionKeysSurviveAPromptRewrite() {
			ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "research", "research it",
					List.of("MarketReport"), "Brief", "write {{ market_report }}", null, null, null, null, null, null,
					null, null, new LlmSpec("gpt-4o-mini", null, 0.2, null, 512, null, null, null, null),
					List.of("search_web"), List.of(new SubagentSpec("researchAssistant", "MarketReport")));
			AgentSpec pack = specWith(GoalStepSpec.exportedGoal("done", "the deliverable", "Brief"), List.of(step),
					List.of());

			ActionStepSpec normalized = AgentSpecNormalizer.normalize(pack).steps().get(0);
			assertThat(normalized.prompt()).contains("{{marketReport}}");
			assertThat(normalized.llm()).isEqualTo(step.llm());
			assertThat(normalized.tools()).containsExactly("search_web");
			assertThat(normalized.subagents()).isEqualTo(step.subagents());
		}

		@Test
		void forcingExportKeepsTheGoalDeclarations() {
			GoalStepSpec goal = new GoalStepSpec(GoalStepSpec.STEP_TYPE, "done", "the deliverable", "FinalDecision",
					null, true, "finalDecision", List.of("OrderRequest"));
			AgentSpec pack = specWith(goal, List.of(), List.of());

			GoalStepSpec normalized = AgentSpecNormalizer.normalize(pack).goal();
			assertThat(normalized.isExported()).isTrue();
			assertThat(normalized.remote()).isTrue();
			assertThat(normalized.exportName()).isEqualTo("finalDecision");
			assertThat(normalized.startingInputTypeNames()).containsExactly("OrderRequest");
		}

	}

}
