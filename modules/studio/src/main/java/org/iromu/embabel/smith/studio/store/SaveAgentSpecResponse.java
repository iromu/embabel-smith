/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

/**
 * The save-a-spec response: whether the spec was stored, the name it was saved under, and
 * a structured error.
 *
 * @param ok whether the spec was stored.
 * @param name the name the spec was saved under.
 * @param error the structured error (null on success).
 * @author Ivan Rodriguez
 */
public record SaveAgentSpecResponse(boolean ok, String name, String error) {

	public static SaveAgentSpecResponse of(String name) {
		return new SaveAgentSpecResponse(true, name, null);
	}

	public static SaveAgentSpecResponse failed(String message) {
		return new SaveAgentSpecResponse(false, null, message);
	}
}
