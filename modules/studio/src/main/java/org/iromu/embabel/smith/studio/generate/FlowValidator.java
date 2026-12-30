/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.generate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;

public final class FlowValidator {

	private static final List<String> INITIAL_TYPES = List.of("UserInput");

	private FlowValidator() {
	}

	public static List<String> issues(AgentSpec spec) {
		List<String> issues = new ArrayList<>();
		if (spec.goal() == null || !spec.goal().isExported()) {
			issues.add("The flow needs an exported goal (the type the run returns).");
		}
		if (spec.steps().isEmpty()) {
			issues.add("The flow needs at least one action step.");
		}
		String goalProblem = goalOutputIssue(spec);
		if (goalProblem != null) {
			issues.add(goalProblem);
		}
		Set<String> produced = new HashSet<>();
		for (ActionStepSpec s : spec.steps()) {
			if (s.outputTypeName() != null) {
				produced.add(s.outputTypeName());
			}
		}
		for (ActionStepSpec s : spec.steps()) {
			for (String input : s.inputTypeNames()) {
				if (!produced.contains(input) && !INITIAL_TYPES.contains(input)) {
					issues.add("Step '" + s.name() + "' needs input '" + input + "', which no step produces.");
				}
			}
		}
		return issues;
	}

	public static String goalOutputIssue(AgentSpec spec) {
		if (spec.goal() == null) {
			// A spec with no goal at all belongs to the exported-goal check above, not to
			// this one.
			return null;
		}
		String goalOutput = spec.goal().outputTypeName();
		if (goalOutput == null || goalOutput.isBlank()) {
			return "The goal needs an output type (the type the run returns).";
		}
		boolean produced = spec.steps().stream().anyMatch((s) -> goalOutput.equals(s.outputTypeName()));
		if (!produced) {
			return "No step produces the goal's output type '" + goalOutput + "'; the goal is unreachable.";
		}
		return null;
	}

}
