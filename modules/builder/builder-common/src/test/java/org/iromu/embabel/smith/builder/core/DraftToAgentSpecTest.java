/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.util.List;
import java.util.Set;

import com.embabel.agent.core.DynamicType;
import com.embabel.agent.core.ValuePropertyDefinition;
import com.embabel.agent.spec.compile.AgentCompilationResult;
import com.embabel.agent.spec.model.GoalSpec;
import com.embabel.agent.spec.model.PromptedActionSpec;
import com.embabel.common.ai.model.LlmOptions;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.GuardrailSpec;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DraftToAgentSpecTest {

	private final DraftToAgentSpec mapper = new DraftToAgentSpec();

	@Test
	void mapsActionsGoalAndTypesToTheSharedAgentSpec() {
		PromptedActionSpec extract = new PromptedActionSpec("extractTopic",
				"Extract the topic from the user's question", LlmOptions.withDefaults(), Set.of("UserInput"),
				"TopicBrief", List.of(), List.of(), 1.0, 1.0, true, "Extract the topic: {{userInput.content}}",
				List.of(), List.of(), List.of(), false, false, "action");

		GoalSpec goal = new GoalSpec("explainer", "Explain the topic", "BackgroundMessage", true, "goal");

		DynamicType topicBrief = new DynamicType("TopicBrief", "A short brief about the topic",
				List.of(new ValuePropertyDefinition("topic", "string")), List.of(), true);

		AgentCompilationResult result = new AgentCompilationResult(List.of(extract), goal, List.of(topicBrief),
				List.of());

		AgentSpec spec = mapper.toAgentSpec(result, "explainer");

		assertThat(spec.name()).isEqualTo("explainer");
		assertThat(spec.version()).isEqualTo("1.0.0");
		assertThat(spec.goal().isExported()).isTrue();
		assertThat(spec.goalOutputType()).isEqualTo("BackgroundMessage");

		assertThat(spec.steps()).hasSize(1);
		ActionStepSpec step = spec.steps().get(0);
		assertThat(step.stepType()).isEqualTo("action");
		assertThat(step.name()).isEqualTo("extractTopic");
		assertThat(step.inputTypeNames()).containsExactly("UserInput");
		assertThat(step.outputTypeName()).isEqualTo("TopicBrief");
		assertThat(step.prompt()).contains("{{userInput.content}}");

		assertThat(spec.types()).hasSize(1);
		DynamicTypeDef type = spec.types().get(0);
		assertThat(type.name()).isEqualTo("TopicBrief");
		assertThat(type.isCreationPermitted()).isTrue();
		assertThat(type.ownProperties()).hasSize(1);
		assertThat(type.ownProperties().get(0).name()).isEqualTo("topic");
		assertThat(type.ownProperties().get(0).type()).isEqualTo("string");
	}

	@Test
	void normalizesAVoidGoalOutputToBackgroundMessage() {
		PromptedActionSpec action = new PromptedActionSpec("explainAndPost",
				"Explain the topic and post it as a background message", LlmOptions.withDefaults(), Set.of("UserInput"),
				"void", List.of(), List.of(), 0.0, 0.0, false, "Explain the topic: {{userInput.content}}", List.of(),
				List.of(), List.of(), false, false, "action");

		// The NL compiler emits a non-exported goal whose output is the degenerate type
		// 'void'.
		GoalSpec goal = new GoalSpec("my-spec-goal", "Explained and posted", "void", false, "goal");
		DynamicType voidType = new DynamicType("void", "Auto-inferred type", List.of(), List.of(), true);

		AgentCompilationResult result = new AgentCompilationResult(List.of(action), goal, List.of(voidType), List.of());

		AgentSpec spec = mapper.toAgentSpec(result, "my-spec");

		assertThat(spec.goal().isExported()).isTrue();
		assertThat(spec.goalOutputType()).isEqualTo("com.embabel.agent.spec.model.BackgroundMessage");
		assertThat(spec.steps()).hasSize(1);
		assertThat(spec.steps().get(0).outputTypeName()).isEqualTo("com.embabel.agent.spec.model.BackgroundMessage");
		assertThat(spec.steps().get(0).inputTypeNames()).containsExactly("UserInput");
		// The degenerate 'void' type is no longer referenced, so it is dropped.
		assertThat(spec.types()).isEmpty();
	}

	@Test
	void remapsOnlyTheTerminalDegenerateActionInAChain() {
		// A -> string -> B -> void(goal). Only B is terminal; A's 'string' output feeds
		// B.
		PromptedActionSpec extract = new PromptedActionSpec("extractBrief", "Extract a brief",
				LlmOptions.withDefaults(), Set.of("UserInput"), "string", List.of(), List.of(), 0.0, 0.0, false,
				"Brief: {{userInput.content}}", List.of(), List.of(), List.of(), false, false, "action");
		PromptedActionSpec post = new PromptedActionSpec("postIt", "Post the brief", LlmOptions.withDefaults(),
				Set.of("string"), "void", List.of(), List.of(), 0.0, 0.0, false, "Post: {{string}}", List.of(),
				List.of(), List.of(), false, false, "action");

		GoalSpec goal = new GoalSpec("g", "done", "void", false, "goal");
		DynamicType stringType = new DynamicType("string", "s", List.of(), List.of(), true);
		DynamicType voidType = new DynamicType("void", "v", List.of(), List.of(), true);

		AgentCompilationResult result = new AgentCompilationResult(List.of(extract, post), goal,
				List.of(stringType, voidType), List.of());

		AgentSpec spec = mapper.toAgentSpec(result, "chain");

		assertThat(spec.goalOutputType()).isEqualTo("com.embabel.agent.spec.model.BackgroundMessage");
		// Non-terminal action (its output feeds another action) is left untouched.
		assertThat(spec.step("extractBrief").outputTypeName()).isEqualTo("string");
		// Terminal degenerate action is remapped so the chain's final output is
		// returnable.
		assertThat(spec.step("postIt").outputTypeName()).isEqualTo("com.embabel.agent.spec.model.BackgroundMessage");
		// The now-unused 'void' type is dropped; 'string' (still referenced) is kept.
		assertThat(spec.types()).extracting(t -> t.name()).containsExactly("string");
	}

	@Test
	void theGoalOutputRemapKeepsTheGuardrailDeclarations() {
		// The remap rebuilds the spec and the remapped step. The public conversion entry
		// never carries declarations, so the remap is exercised directly.
		List<GuardrailSpec> agentRails = List
			.of(new GuardrailSpec("deterministic", "reply", "secrets", "sk-abc123", null, null, "CRITICAL"));
		List<GuardrailSpec> stepRails = List
			.of(new GuardrailSpec("model-based", "reply", "policy", null, "Check company policy.", null, "WARNING"));
		ActionStepSpec terminal = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "postIt", "Post the brief",
				List.of("string"), "void", "Post: {{string}}", null, null, null, null, null, null, null, null, null,
				null, null, stepRails);
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("chain", "1.0.0"),
				GoalStepSpec.exportedGoal("g", "done", "void"), null, List.of(terminal), List.of(), List.of(),
				agentRails);

		AgentSpec normalized = mapper.normalizeGoalOutput(spec);

		assertThat(normalized.goalOutputType()).isEqualTo("com.embabel.agent.spec.model.BackgroundMessage");
		assertThat(normalized.steps().get(0).guardrails()).isEqualTo(stepRails);
		assertThat(normalized.guardrails()).isEqualTo(agentRails);
	}

}
