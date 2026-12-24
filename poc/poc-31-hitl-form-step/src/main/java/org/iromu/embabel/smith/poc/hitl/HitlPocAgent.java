/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.poc.hitl;

import java.util.List;
import java.util.Set;

import com.embabel.agent.core.Agent;
import com.embabel.agent.core.DynamicType;
import com.embabel.agent.core.Export;
import com.embabel.agent.core.Goal;
import com.embabel.agent.core.ValuePropertyDefinition;

/**
 * The POC's agent: one goal, one action, one dynamic output type. The type is declared,
 * not compiled — two value properties, no Class behind them — and the goal's input
 * binding is the output-derived entry SmithGoalSpec emits, so the platform's own planning
 * and bind machinery has exactly the shape a spec-built form step would carry.
 *
 * @author Ivan Rodriguez
 */
public final class HitlPocAgent {

	public static final String TYPE_NAME = "SetpointApproval";

	public static final String BINDING = "setpointApproval";

	private HitlPocAgent() {
	}

	public static DynamicType setpointType() {
		return new DynamicType(TYPE_NAME, "The setpoints the operator approved",
				List.of(new ValuePropertyDefinition("targetTemperature", "number"),
						new ValuePropertyDefinition("mode", "string")),
				List.of(), true);
	}

	public static Agent build(String name) {
		DynamicType type = setpointType();
		DynamicFormAwaitable awaitable = new DynamicFormAwaitable(type, BINDING, "Approve the setpoints");
		ParkAction action = new ParkAction("captureSetpoints", awaitable,
				Set.of(HitlPocBindings.ioBinding(BINDING, TYPE_NAME)));
		Goal goal = new Goal("approveSetpoints", "The operator has approved the setpoints", Set.of(),
				Set.of(HitlPocBindings.ioBinding(BINDING, TYPE_NAME)), type, (worldState) -> 0.0, Set.of(), Set.of(),
				new Export());
		// The @JvmOverloads secondary constructor: the primary's Semver parameter is a
		// value class with no Java-visible form, and this one derives the agent's
		// domainTypes from the action's, which is where the POC's type is declared.
		return new Agent(name, "poc-31-hitl", "0.0.1", "The HITL form-step POC agent", Set.of(goal), List.of(action));
	}

}
