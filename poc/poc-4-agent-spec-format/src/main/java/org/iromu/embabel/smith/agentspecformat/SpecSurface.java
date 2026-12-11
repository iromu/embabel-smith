/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.agentspecformat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.iromu.embabel.smith.common.model.ActionStepSpec;
import org.iromu.embabel.smith.common.model.AgentSpec;
import org.iromu.embabel.smith.common.model.GoalStepSpec;

/**
 * The exported-goal-as-spec primitive (POC 4).
 *
 * @author Ivan Rodriguez
 */
public class SpecSurface {

	/**
	 * Whether the pack exposes a callable spec (an exported goal).
	 * @param pack the agent spec to inspect
	 * @return true when the pack's goal is exported
	 */
	public boolean isCallableSpec(AgentSpec pack) {
		GoalStepSpec goal = pack.goal();
		return goal != null && goal.isExported();
	}

	/**
	 * The pack's callable spec (its exported goal), or {@code null} when the goal is not
	 * exported — in which case no callable spec is exposed.
	 * @param pack the agent spec to inspect
	 * @return the exported goal, or {@code null} when it is not exported
	 */
	public GoalStepSpec callableSpec(AgentSpec pack) {
		GoalStepSpec goal = pack.goal();
		return (goal != null && goal.isExported()) ? goal : null;
	}

	// Assumes a single-input chain: only each step's first input type is traced back.
	public List<ActionStepSpec> actionChain(AgentSpec pack) {
		List<ActionStepSpec> chain = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		String needed = pack.goalOutputType();
		while (needed != null && !seen.contains(needed)) {
			seen.add(needed);
			ActionStepSpec producer = findProducer(pack, needed);
			if (producer == null) {
				break; // entry type reached: no step produces it
			}
			chain.add(0, producer);
			needed = producer.inputTypeNames().isEmpty() ? null : producer.inputTypeNames().get(0);
		}
		return chain;
	}

	private ActionStepSpec findProducer(AgentSpec pack, String typeName) {
		return pack.steps().stream().filter((s) -> typeName.equals(s.outputTypeName())).findFirst().orElse(null);
	}

}
