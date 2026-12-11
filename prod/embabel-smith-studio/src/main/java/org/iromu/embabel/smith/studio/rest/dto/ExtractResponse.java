/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest.dto;

public record ExtractResponse(String description, String error, String errorCode) {

	public static ExtractResponse of(String description) {
		return new ExtractResponse(description, null, null);
	}

	public static ExtractResponse noEndpoint(String message) {
		return new ExtractResponse(null, message, "MODEL_NOT_CONFIGURED");
	}

	public static ExtractResponse failed(String message) {
		return new ExtractResponse(null, message, null);
	}
}
