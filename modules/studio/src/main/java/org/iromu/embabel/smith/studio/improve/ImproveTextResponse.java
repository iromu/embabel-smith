/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.improve;

/**
 * The result of an on-demand improve: the revised text, or the reason there is none.
 *
 * @param improved the revised text, null when the request was refused.
 * @param error why the request was refused, null on success.
 * @param errorCode {@code MODEL_NOT_CONFIGURED} when no model endpoint is bound, else
 * null.
 * @author Ivan Rodriguez
 */
public record ImproveTextResponse(String improved, String error, String errorCode) {

	public static ImproveTextResponse of(String improved) {
		return new ImproveTextResponse(improved, null, null);
	}

	public static ImproveTextResponse noEndpoint(String message) {
		return new ImproveTextResponse(null, message, "MODEL_NOT_CONFIGURED");
	}

	public static ImproveTextResponse failed(String message) {
		return new ImproveTextResponse(null, message, null);
	}

}
