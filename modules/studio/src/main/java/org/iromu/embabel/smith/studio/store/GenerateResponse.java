/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.AgentSpec;

public record GenerateResponse(AgentSpec pack, List<String> issues, String error, String errorCode) {

	public static GenerateResponse of(AgentSpec pack, List<String> issues) {
		return new GenerateResponse(pack, issues, null, null);
	}

	public static GenerateResponse noEndpoint(String message) {
		return new GenerateResponse(null, null, message, "MODEL_NOT_CONFIGURED");
	}

	public static GenerateResponse failed(String message) {
		return new GenerateResponse(null, null, message, null);
	}
}
