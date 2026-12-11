/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.ui.dto;

import java.util.List;

import org.iromu.embabel.smith.refinement.RefinementRunner;

/**
 * The result of the eval/refinement pane.
 *
 * @author Ivan Rodriguez
 */
public record EvalResponse(String error, String specName, String stepName, double beforeScore, double afterScore,
		boolean refined, boolean improved, String revisedPrompt, List<String> failingInputs) {

	public static EvalResponse error(String error) {
		return new EvalResponse(error, null, null, 0.0, 0.0, false, false, null, List.of());
	}

	public static EvalResponse from(RefinementRunner.RefinementOutcome outcome, String specName, String stepName) {
		return new EvalResponse(null, specName, stepName, round4(outcome.beforeScore()), round4(outcome.afterScore()),
				outcome.revisedPrompt() != null, outcome.improved(), outcome.revisedPrompt(), outcome.failingInputs());
	}

	private static double round4(double v) {
		return Math.round(v * 10000.0) / 10000.0;
	}
}
