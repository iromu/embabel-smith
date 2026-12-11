/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.remote;

// A refusal passes through with the sidecar's status and body untouched — never replaced by a composed result.
public record ExecuteResult(boolean success, String urlProbed, String output, Integer status, String sidecarBody,
		String error) {

	public static ExecuteResult executed(String urlProbed, String output) {
		return new ExecuteResult(true, urlProbed, output, null, null, null);
	}

	public static ExecuteResult refused(String urlProbed, int status, String sidecarBody) {
		return new ExecuteResult(false, urlProbed, null, status, sidecarBody, null);
	}

	public static ExecuteResult unreachable(String urlProbed, String error) {
		return new ExecuteResult(false, urlProbed, null, null, null, error);
	}

}
