/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

/**
 * The save-an-multi-agent-spec response: whether the spec was stored, the name it was
 * saved under, and a structured error.
 *
 * @param ok whether the multi-agent-spec was stored.
 * @param name the name the multi-agent-spec was saved under.
 * @param error the structured error (null on success).
 * @author Ivan Rodriguez
 */
public record SaveMultiAgentSpecResponse(boolean ok, String name, String error) {

	public static SaveMultiAgentSpecResponse of(String name) {
		return new SaveMultiAgentSpecResponse(true, name, null);
	}

	public static SaveMultiAgentSpecResponse failed(String message) {
		return new SaveMultiAgentSpecResponse(false, null, message);
	}

}
