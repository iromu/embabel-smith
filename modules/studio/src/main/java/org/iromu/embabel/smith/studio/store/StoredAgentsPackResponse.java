/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import org.iromu.embabel.smith.specformat.model.AgentsPack;

/**
 * The load-a-saved-agents-pack response: the reloaded {@link AgentsPack} (serialisable to
 * the frontend's multi-agent canvas shape) or a structured error when no such agents-pack
 * is stored.
 *
 * @param pack the reloaded agents-pack (null on failure).
 * @param error the structured error (null on success).
 * @author Ivan Rodriguez
 */
public record StoredAgentsPackResponse(AgentsPack pack, String error) {

	public static StoredAgentsPackResponse of(AgentsPack pack) {
		return new StoredAgentsPackResponse(pack, null);
	}

	public static StoredAgentsPackResponse failed(String message) {
		return new StoredAgentsPackResponse(null, message);
	}
}
