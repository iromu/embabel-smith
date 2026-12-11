/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.ui.dto;

import java.util.List;

/**
 * One eval task as submitted from the canvas.
 *
 * @author Ivan Rodriguez
 */
public record EvalTask(String input, String acceptanceCriteria, String mustContain) {

	/**
	 * The default task set when the request supplies none — a couple of goal-type probes.
	 */
	public static final List<EvalTask> DEFAULTS = List.of(
			new EvalTask("Explain how a coffee machine works", "a plain-language explainer about coffee machines",
					"coffee"),
			new EvalTask("Explain what a black hole is", "an explanation of black holes", "black hole"));

}
