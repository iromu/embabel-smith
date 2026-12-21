/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

/**
 * The save-an-agents-pack response: whether the pack was stored, the name it was saved
 * under, and a structured error.
 *
 * @param ok whether the agents-pack was stored.
 * @param name the name the agents-pack was saved under.
 * @param error the structured error (null on success).
 * @author Ivan Rodriguez
 */
public record SaveAgentsPackResponse(boolean ok, String name, String error) {

	public static SaveAgentsPackResponse of(String name) {
		return new SaveAgentsPackResponse(true, name, null);
	}

	public static SaveAgentsPackResponse failed(String message) {
		return new SaveAgentsPackResponse(false, null, message);
	}

}
