/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.AgentSpec;

/**
 * The load-a-saved-spec response: the reloaded {@link AgentSpec} (serialisable to the
 * frontend's ComposeSpec shape) or a structured error when no such spec is stored,
 * carrying the spec's validation findings beside it.
 *
 * @param spec the reloaded agent spec (null on failure).
 * @param error the structured error (null on success).
 * @param warnings the spec's validation findings (empty when it validates clean).
 * @author Ivan Rodriguez
 */
public record StoredAgentSpecResponse(AgentSpec spec, String error, List<String> warnings) {

	public static StoredAgentSpecResponse of(AgentSpec spec) {
		return new StoredAgentSpecResponse(spec, null, List.of());
	}

	public static StoredAgentSpecResponse of(AgentSpec spec, List<String> warnings) {
		return new StoredAgentSpecResponse(spec, null, warnings);
	}

	public static StoredAgentSpecResponse failed(String message) {
		return new StoredAgentSpecResponse(null, message, List.of());
	}
}
