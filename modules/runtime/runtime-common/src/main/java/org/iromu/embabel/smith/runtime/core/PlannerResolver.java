/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.Arrays;

import com.embabel.agent.api.common.PlannerType;
import org.iromu.embabel.smith.specformat.model.AgentSpec;

public class PlannerResolver {

	public PlannerType resolve(String runOverride, AgentSpec goalPack) {
		return decide(runOverride, goalPack).planner();
	}

	public Decision decide(String runOverride, AgentSpec goalPack) {
		String packDefault = declaredDefault(goalPack);
		String chosen = firstNonBlank(runOverride, packDefault);
		if (chosen == null) {
			return new Decision(PlannerType.GOAP, Origin.PLATFORM_DEFAULT, null);
		}
		Origin origin = isNotBlank(runOverride) ? Origin.RUN_CHOICE : Origin.PACK_DEFAULT;
		return new Decision(known(chosen), origin, packDefault);
	}

	private static String declaredDefault(AgentSpec goalPack) {
		if (goalPack == null || goalPack.manifest() == null) {
			return null;
		}
		return goalPack.manifest().defaultPlanner();
	}

	private static PlannerType known(String chosen) {
		try {
			return PlannerType.valueOf(chosen.trim().toUpperCase());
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

		/** The per-run flag named it, whatever the pack's manifest says. */
		RUN_CHOICE,
		/** The goal pack's manifest named it and no run flag was given. */
		PACK_DEFAULT,
		/** Neither said, so the platform's deterministic default applies. */
		PLATFORM_DEFAULT

	}

	public record Decision(PlannerType planner, Origin origin, String packDefault) {

		public String describe() {
			if (this.origin == Origin.RUN_CHOICE) {
				return describeRunChoice();
			}
			if (this.origin == Origin.PACK_DEFAULT) {
				return "planner: " + strategy() + " (the pack manifest's defaultPlanner)";
			}
			return "planner: " + strategy() + " (neither the run nor the pack named one)";
		}

		private String describeRunChoice() {
			if (isBlank(this.packDefault)) {
				return "planner: " + strategy() + " (the run's choice; the pack named no default)";
			}
			return "planner: " + strategy() + " (the run's choice, overriding the pack's default "
					+ this.packDefault.trim() + ")";
		}

		private String strategy() {
			// The 1.5.4 DefaultPlannerFactory maps SUPERVISOR to AStarGoapPlanner.
			// The name is not a fourth algorithm, so the line names the one that ran.
			return (this.planner == PlannerType.SUPERVISOR) ? this.planner.name() + " [A* GOAP]" : this.planner.name();
		}

	}

}
