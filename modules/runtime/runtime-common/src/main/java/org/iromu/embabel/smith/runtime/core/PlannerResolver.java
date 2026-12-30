/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.Arrays;
import java.util.Locale;

import com.embabel.agent.api.common.PlannerType;
import org.iromu.embabel.smith.specformat.model.AgentSpec;

public class PlannerResolver {

	public PlannerType resolve(String runOverride, AgentSpec goalSpec) {
		return decide(runOverride, goalSpec).planner();
	}

	public Decision decide(String runOverride, AgentSpec goalSpec) {
		String specDefault = declaredDefault(goalSpec);
		String chosen = firstNonBlank(runOverride, specDefault);
		if (chosen == null) {
			return new Decision(PlannerType.GOAP, Origin.PLATFORM_DEFAULT, null);
		}
		Origin origin = isNotBlank(runOverride) ? Origin.RUN_CHOICE : Origin.SPEC_DEFAULT;
		return new Decision(known(chosen), origin, specDefault);
	}

	private static String declaredDefault(AgentSpec goalSpec) {
		if (goalSpec == null || goalSpec.manifest() == null) {
			return null;
		}
		return goalSpec.manifest().defaultPlanner();
	}

	private static PlannerType known(String chosen) {
		try {
			return PlannerType.valueOf(chosen.trim().toUpperCase(Locale.ROOT));
		}
		catch (IllegalArgumentException ex) {
			throw new IllegalArgumentException("Unknown planner '" + chosen + "'. Supported: "
					+ String.join(", ", Arrays.stream(PlannerType.values()).map(Enum::name).toList()), ex);
		}
	}

	private static String firstNonBlank(String... candidates) {
		for (String c : candidates) {
			if (isNotBlank(c)) {
				return c;
			}
		}
		return null;
	}

	private static boolean isNotBlank(String value) {
		return value != null && !value.isBlank();
	}

	private static boolean isBlank(String value) {
		return !isNotBlank(value);
	}

	/**
	 * Which of the two settings named the planner a run used.
	 */
	public enum Origin {

		/** The per-run flag named it, whatever the spec's manifest says. */
		RUN_CHOICE,
		/** The goal spec's manifest named it and no run flag was given. */
		SPEC_DEFAULT,
		/** Neither said, so the platform's deterministic default applies. */
		PLATFORM_DEFAULT

	}

	public record Decision(PlannerType planner, Origin origin, String specDefault) {

		public String describe() {
			if (this.origin == Origin.RUN_CHOICE) {
				return describeRunChoice();
			}
			if (this.origin == Origin.SPEC_DEFAULT) {
				return "planner: " + strategy() + " (the spec manifest's defaultPlanner)";
			}
			return "planner: " + strategy() + " (neither the run nor the spec named one)";
		}

		private String describeRunChoice() {
			if (isBlank(this.specDefault)) {
				return "planner: " + strategy() + " (the run's choice; the spec named no default)";
			}
			return "planner: " + strategy() + " (the run's choice, overriding the spec's default "
					+ this.specDefault.trim() + ")";
		}

		private String strategy() {
			// The 1.5.4 DefaultPlannerFactory maps SUPERVISOR to AStarGoapPlanner.
			// The name is not a fourth algorithm, so the line names the one that ran.
			return (this.planner == PlannerType.SUPERVISOR) ? this.planner.name() + " [A* GOAP]" : this.planner.name();
		}

	}

}
