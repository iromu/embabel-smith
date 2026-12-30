/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

/**
 * The manifest of an {@link MultiAgentSpec}: name, version, and its agents in run order —
 * each entry a member spec's name, optionally carrying the member's provenance.
 *
 * @author Ivan Rodriguez
 */
@JsonInclude(Include.NON_NULL)
public record MultiAgentSpecManifest(String process, String version, List<AgentSpecEntry> agents) {

	public MultiAgentSpecManifest {
		agents = (agents != null) ? List.copyOf(agents) : List.of();
	}

	public MultiAgentSpecManifest(String process, String version) {
		this(process, version, List.of());
	}

}
