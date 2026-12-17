/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.AgentsPack;

/**
 * The load-a-saved-agents-pack response: the reloaded {@link AgentsPack} (serialisable to
 * the frontend's multi-agent canvas shape) or a structured error when no such agents-pack
 * is stored, carrying the pack's validation findings beside it.
 *
 * @param pack the reloaded agents-pack (null on failure).
 * @param error the structured error (null on success).
 * @param warnings the pack's validation findings (empty when it validates clean).
 * @author Ivan Rodriguez
 */
public record StoredAgentsPackResponse(AgentsPack pack, String error, List<String> warnings) {

	public static StoredAgentsPackResponse of(AgentsPack pack) {
		return new StoredAgentsPackResponse(pack, null, List.of());
	}

	public static StoredAgentsPackResponse of(AgentsPack pack, List<String> warnings) {
		return new StoredAgentsPackResponse(pack, null, warnings);
	}

	public static StoredAgentsPackResponse failed(String message) {
		return new StoredAgentsPackResponse(null, message, List.of());
	}
}
