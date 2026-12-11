/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest.dto;

import java.util.List;

public record EvalResponse(String error, String errorCode, String spec, Double score, int refinementCount,
		List<String> failingTasks, boolean passed, String revisedPrompt) {

	public static EvalResponse ok(String spec, double score, int refinementCount, List<String> failingTasks,
			boolean passed, String revisedPrompt) {
		return new EvalResponse(null, null, spec, score, refinementCount, failingTasks, passed, revisedPrompt);
	}

	public static EvalResponse error(String error) {
		return new EvalResponse(error, null, null, null, 0, List.of(), false, null);
	}

	/** The structured "no model endpoint" error. */
	public static EvalResponse noEndpoint(String message) {
		return new EvalResponse(message, "MODEL_NOT_CONFIGURED", null, null, 0, List.of(), false, null);
	}
}
