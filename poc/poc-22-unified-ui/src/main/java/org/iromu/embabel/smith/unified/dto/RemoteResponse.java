/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.unified.dto;

/**
 * The result of a remote invocation (POC 16).
 *
 * @author Ivan Rodriguez
 */
public record RemoteResponse(boolean running, String error, String action, String result, String mcpUrl) {

	public static RemoteResponse ok(String action, String result, String mcpUrl) {
		return new RemoteResponse(true, null, action, result, mcpUrl);
	}

	public static RemoteResponse notRunning(String error, String mcpUrl) {
		return new RemoteResponse(false, error, null, null, mcpUrl);
	}
}
