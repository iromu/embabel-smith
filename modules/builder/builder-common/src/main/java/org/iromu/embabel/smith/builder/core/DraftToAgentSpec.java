/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.embabel.agent.core.DomainType;
import com.embabel.agent.core.DynamicType;
import com.embabel.agent.core.NamedPropertyDefinition;
import com.embabel.agent.spec.compile.AgentCompilationResult;
import com.embabel.agent.spec.model.GoalSpec;
import com.embabel.agent.spec.model.PromptedActionSpec;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.PropertyDef;
import org.iromu.embabel.smith.specformat.model.ReferenceSpec;

public class DraftToAgentSpec {

	public AgentSpec toAgentSpec(AgentCompilationResult result, String agentName) {
		List<ActionStepSpec> steps = result.getActions().stream().map(this::toActionStep).toList();
		GoalStepSpec goal = (result.getGoal() != null) ? toGoal(result.getGoal()) : null;
		List<DynamicTypeDef> types = result.getIntermediateTypes().stream().map(this::toType).toList();
		AgentSpecManifest manifest = new AgentSpecManifest(agentName, "1.0.0");
		return normalizeGoalOutput(new AgentSpec(manifest, goal, steps, types));
	}

	// A void or no-op goal output is never returnable — the GOAP plan STUCKs or
	// "succeeds" with nothing to return — so the goal and its producing action are
	// remapped to BackgroundMessage.
	// Package-visible: the conversion test exercises the goal-output remap directly,
	// since the public entry's compilation result carries no declarations to preserve.
	AgentSpec normalizeGoalOutput(AgentSpec spec) {
		GoalStepSpec goal = spec.goal();
		String goalOutput = (goal != null) ? goal.outputTypeName() : null;
		if (goalOutput == null || !isNonReturnable(goalOutput)) {
			return spec; // goal output is a concrete, returnable type — leave the draft
							// as-is
		}
		List<ActionStepSpec> steps = spec.steps()
			.stream()
			.map((s) -> goalOutput.equals(s.outputTypeName()) ? withOutput(s, BACKGROUND_MESSAGE) : s)
			.toList();
		GoalStepSpec newGoal = GoalStepSpec.exportedGoal(goal.name(), goal.description(), BACKGROUND_MESSAGE);
		Set<String> used = new HashSet<>();
		used.add(BACKGROUND_MESSAGE);
		for (ActionStepSpec s : steps) {
			used.addAll(s.inputTypeNames());
			if (s.outputTypeName() != null) {
				used.add(s.outputTypeName());
			}
		}
		List<DynamicTypeDef> types = spec.types().stream().filter((t) -> used.contains(t.name())).toList();
		return new AgentSpec(spec.manifest(), newGoal, spec.presentation(), steps, spec.formSteps(), types,
				spec.guardrails());
	}

	private boolean isNonReturnable(String type) {
		return NON_RETURNABLE_OUTPUTS.contains(type) || USER_INPUT.equals(type) || SYSTEM_INPUT.equals(type);
	}

	private ActionStepSpec withOutput(ActionStepSpec s, String output) {
		return new ActionStepSpec(s.stepType(), s.name(), s.description(), s.inputTypeNames(), output, s.prompt(),
				s.pre(), s.post(), s.cost(), s.value(), s.canRerun(), s.nullable(), s.toolGroups(), s.references(),
				s.llm(), s.tools(), s.subagents(), s.guardrails());
	}

	/**
	 * Goal output types that are not concrete, returnable types (the runtime can't return
	 * them).
	 */
	private static final Set<String> NON_RETURNABLE_OUTPUTS = Set.of("void", "string", "integer", "long", "number",
			"double", "float", "boolean", "char", "java.lang.Void", "java.lang.String", "java.lang.Integer",
			"java.lang.Long", "java.lang.Double", "java.lang.Float", "java.lang.Boolean", "java.lang.Character");

	/** The canonical goal-output type a spec returns to the user. */
	private static final String BACKGROUND_MESSAGE = "com.embabel.agent.spec.model.BackgroundMessage";

	/**
	 * The framework's entry types — a goal that "outputs" one of these is a no-op (it
	 * echoes its input).
	 */
	private static final String USER_INPUT = "com.embabel.agent.domain.io.UserInput";

	private static final String SYSTEM_INPUT = "com.embabel.agent.domain.io.SystemInput";

	private ActionStepSpec toActionStep(PromptedActionSpec spec) {
		return new ActionStepSpec(ActionStepSpec.STEP_TYPE, spec.getName(), spec.getDescription(),
				new ArrayList<>(spec.getInputTypeNames()), spec.getOutputTypeName(), spec.getPrompt(), spec.getPre(),
				spec.getPost(), spec.getCost(), spec.getValue(), spec.getCanRerun(), spec.getNullable(),
				spec.getToolGroups(), spec.getReferences().stream().map(ReferenceSpec::of).toList());
	}

	private GoalStepSpec toGoal(GoalSpec spec) {
		// A agent spec exposes exactly one callable spec, and that spec IS its goal — so
		// the goal is exported by definition, independent of the NL compiler's export
		// flag (a general-purpose default that is false for a freshly compiled agent
		// goal). Forcing it here keeps the builder's output conforming to the format
		// invariant; downstream validation still guards everything else.
		return GoalStepSpec.exportedGoal(spec.getName(), spec.getDescription(), spec.getOutputTypeName());
	}

	private DynamicTypeDef toType(DynamicType type) {
		List<PropertyDef> properties = type.getOwnProperties()
			.stream()
			.map((p) -> new PropertyDef(p.getName(),
					(p instanceof NamedPropertyDefinition named) ? named.getType() : null, p.getDescription()))
			.toList();
		List<String> parents = type.getParents().stream().map(DomainType::getName).toList();
		return new DynamicTypeDef(type.getName(), type.getDescription(), properties, parents, true);
	}

}
