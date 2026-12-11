/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.gencmp;

import java.util.List;

import com.embabel.agent.core.DomainType;
import com.embabel.agent.core.DynamicType;
import com.embabel.agent.core.NamedPropertyDefinition;
import com.embabel.agent.spec.compile.AgentCompilationResult;
import com.embabel.agent.spec.model.GoalSpec;
import com.embabel.agent.spec.model.PromptedActionSpec;
import org.iromu.embabel.smith.common.model.ActionStepSpec;
import org.iromu.embabel.smith.common.model.AgentSpec;
import org.iromu.embabel.smith.common.model.AgentSpecManifest;
import org.iromu.embabel.smith.common.model.DynamicTypeDef;
import org.iromu.embabel.smith.common.model.GoalStepSpec;
import org.iromu.embabel.smith.common.model.PropertyDef;

/**
 * The seam between Embabel's NL-compiler output ({@link AgentCompilationResult}) and the
 * shared agent spec format ({@link AgentSpec}) — a minimal version of the builder's
 * {@code DraftToAgentSpec}. It maps the compiler's actions, goal and intermediate types
 * and force-exports the goal (a freshly compiled agent's goal is callable by definition).
 * The builder's further goal-output normalisation is intentionally omitted so this POC
 * reports the compiler's raw output.
 *
 * @author Ivan Rodriguez
 */
public class CompilationResultToAgentSpec {

	public AgentSpec toAgentSpec(AgentCompilationResult result, String agentName) {
		List<ActionStepSpec> steps = result.getActions().stream().map(this::toActionStep).toList();
		GoalStepSpec goal = (result.getGoal() != null) ? toGoal(result.getGoal()) : null;
		List<DynamicTypeDef> types = result.getIntermediateTypes().stream().map(this::toType).toList();
		return new AgentSpec(new AgentSpecManifest(agentName, "1.0.0"), goal, steps, types);
	}

	private ActionStepSpec toActionStep(PromptedActionSpec spec) {
		return new ActionStepSpec(ActionStepSpec.STEP_TYPE, spec.getName(), spec.getDescription(),
				List.copyOf(spec.getInputTypeNames()), spec.getOutputTypeName(), spec.getPrompt(), spec.getPre(),
				spec.getPost(), spec.getCost(), spec.getValue(), spec.getCanRerun(), spec.getNullable(),
				spec.getToolGroups());
	}

	private GoalStepSpec toGoal(GoalSpec spec) {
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
