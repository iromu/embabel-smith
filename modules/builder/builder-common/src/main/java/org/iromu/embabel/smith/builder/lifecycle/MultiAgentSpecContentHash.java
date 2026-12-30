/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.lifecycle;

import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;

/**
 * Content hash of a process: every spec's {@link SpecContentHash} under the process name,
 * in run order — the same specs wired differently are a different process.
 *
 * @author Ivan Rodriguez
 */
public final class MultiAgentSpecContentHash {

	private MultiAgentSpecContentHash() {
	}

	/**
	 * The hash of a process as published.
	 * @param multiAgentSpec the multi-agent-spec to hash
	 * @return the hex sha-256 of its canonical form
	 */
	public static String of(MultiAgentSpec multiAgentSpec) {
		StringBuilder canonical = new StringBuilder("process:").append(multiAgentSpec.process()).append('\n');
		for (AgentSpec spec : multiAgentSpec.agents()) {
			canonical.append("spec:").append(SpecContentHash.of(spec)).append('\n');
		}
		return ContentHash.sha256Hex(canonical.toString());
	}

}
