/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest.dto;

public record RunResponse(boolean success, String output, String error, String errorCode, String runId) {

	public static RunResponse ok(String output, String runId) {
		return new RunResponse(true, output, null, null, runId);
	}

	public static RunResponse failed(String error, String runId) {
		return new RunResponse(false, null, error, null, runId);
	}

	public static RunResponse error(String error) {
		return new RunResponse(false, null, error, null, null);
	}

	/**
	 * The structured "no model endpoint" error (the endpoint-gated panes render a banner
	 * for it).
	 */
	public static RunResponse noEndpoint(String message) {
		return new RunResponse(false, null, message, "MODEL_NOT_CONFIGURED", null);
	}
}
