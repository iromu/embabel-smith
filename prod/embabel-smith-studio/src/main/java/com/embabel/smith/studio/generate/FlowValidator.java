/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.generate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.embabel.smith.common.model.ActionStepSpec;
import com.embabel.smith.common.model.AgentSpec;

/**
 * The flow-soundness check for a generated (or authored) pack, mirroring the Compose
 * editor's client-side rule: the goal must be reachable (some step produces its output
 * type) and every step input must be fed (produced by some step, or an initial type).
 * Returns the list of problems — empty when the flow is sound.
 *
 * @author Ivan Rodriguez
 */
public final class FlowValidator {

	private static final List<String> INITIAL_TYPES = List.of("UserInput");

	private FlowValidator() {
	}

	public static List<String> issues(AgentSpec pack) {
		List<String> issues = new ArrayList<>();
		if (pack.goal() == null || !pack.goal().isExported()) {
			issues.add("The flow needs an exported goal (the type the run returns).");
		}
		if (pack.steps().isEmpty()) {
			issues.add("The flow needs at least one action step.");
		}
		String goalProblem = goalOutputIssue(pack);
		if (goalProblem != null) {
			issues.add(goalProblem);
		}
		Set<String> produced = new HashSet<>();
		for (ActionStepSpec s : pack.steps()) {
			if (s.outputTypeName() != null) {
				produced.add(s.outputTypeName());
			}
		}
		for (ActionStepSpec s : pack.steps()) {
			for (String input : s.inputTypeNames()) {
				if (!produced.contains(input) && !INITIAL_TYPES.contains(input)) {
					issues.add("Step '" + s.name() + "' needs input '" + input + "', which no step produces.");
				}
			}
		}
		return issues;
	}

	/**
	 * The goal half of the flow check, for callers guarding only reachability: the goal
	 * must name the type a run returns, and some step must produce it. A goal naming no
	 * output type asks for nothing, so no step is required to satisfy it and the pack has
	 * no terminus to plan towards or draw.
	 * @param pack the pack to check.
	 * @return the problem, or {@code null} when the goal's output type is named and
	 * produced.
	 */
	public static String goalOutputIssue(AgentSpec pack) {
		if (pack.goal() == null) {
			// A pack with no goal at all belongs to the exported-goal check above, not to
			// this one.
			return null;
		}
		String goalOutput = pack.goal().outputTypeName();
		if (goalOutput == null || goalOutput.isBlank()) {
			return "The goal needs an output type (the type the run returns).";
		}
		boolean produced = pack.steps().stream().anyMatch((s) -> goalOutput.equals(s.outputTypeName()));
		if (!produced) {
			return "No step produces the goal's output type '" + goalOutput + "'; the goal is unreachable.";
		}
		return null;
	}

}
