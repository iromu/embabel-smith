/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

/**
 * The manifest of an {@link AgentsPack}: name, version, and its agents' pack names in run
 * order.
 *
 * @author Ivan Rodriguez
 */
@JsonInclude(Include.NON_NULL)
public record AgentsPackManifest(String process, String version, List<String> agents) {

	public AgentsPackManifest {
		agents = (agents != null) ? List.copyOf(agents) : List.of();
	}

	public AgentsPackManifest(String process, String version) {
		this(process, version, List.of());
	}

}
