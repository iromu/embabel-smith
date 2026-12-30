/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;

/**
 * The load-a-saved-multi-agent-spec response: the reloaded {@link MultiAgentSpec}
 * (serialisable to the frontend's multi-agent canvas shape) or a structured error when no
 * such multi-agent-spec is stored, carrying the spec's validation findings beside it.
 *
 * @param spec the reloaded multi-agent-spec (null on failure).
 * @param error the structured error (null on success).
 * @param warnings the spec's validation findings (empty when it validates clean).
 * @author Ivan Rodriguez
 */
public record StoredMultiAgentSpecResponse(MultiAgentSpec spec, String error, List<String> warnings) {

	public static StoredMultiAgentSpecResponse of(MultiAgentSpec spec) {
		return new StoredMultiAgentSpecResponse(spec, null, List.of());
	}

	public static StoredMultiAgentSpecResponse of(MultiAgentSpec spec, List<String> warnings) {
		return new StoredMultiAgentSpecResponse(spec, null, warnings);
	}

	public static StoredMultiAgentSpecResponse failed(String message) {
		return new StoredMultiAgentSpecResponse(null, message, List.of());
	}
}
