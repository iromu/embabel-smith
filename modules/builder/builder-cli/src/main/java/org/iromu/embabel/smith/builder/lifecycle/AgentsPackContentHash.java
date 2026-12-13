/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.lifecycle;

import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentsPack;

/**
 * Content hash of a process: every pack's {@link SpecContentHash} under the process name,
 * in run order — the same packs wired differently are a different process.
 *
 * @author Ivan Rodriguez
 */
public final class AgentsPackContentHash {

	private AgentsPackContentHash() {
	}

	/**
	 * The hash of a process as published.
	 * @param agentsPack the agents-pack to hash
	 * @return the hex sha-256 of its canonical form
	 */
	public static String of(AgentsPack agentsPack) {
		StringBuilder canonical = new StringBuilder("process:").append(agentsPack.process()).append('\n');
		for (AgentSpec pack : agentsPack.agents()) {
			canonical.append("pack:").append(SpecContentHash.of(pack)).append('\n');
		}
		return ContentHash.sha256Hex(canonical.toString());
	}

}
