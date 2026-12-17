/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.AgentSpec;

/**
 * The load-a-saved-pack response: the reloaded {@link AgentSpec} (serialisable to the
 * frontend's ComposePack shape) or a structured error when no such pack is stored,
 * carrying the pack's validation findings beside it.
 *
 * @param pack the reloaded agent spec (null on failure).
 * @param error the structured error (null on success).
 * @param warnings the pack's validation findings (empty when it validates clean).
 * @author Ivan Rodriguez
 */
public record StoredPackResponse(AgentSpec pack, String error, List<String> warnings) {

	public static StoredPackResponse of(AgentSpec pack) {
		return new StoredPackResponse(pack, null, List.of());
	}

	public static StoredPackResponse of(AgentSpec pack, List<String> warnings) {
		return new StoredPackResponse(pack, null, warnings);
	}

	public static StoredPackResponse failed(String message) {
		return new StoredPackResponse(null, message, List.of());
	}
}
