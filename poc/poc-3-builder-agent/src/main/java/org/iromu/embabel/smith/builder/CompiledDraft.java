/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder;

import java.util.List;

import org.iromu.embabel.smith.common.model.AgentSpec;

/**
 * The output of the compileFromDescription step: a draft spec together with any issues
 * the compiler surfaced.
 *
 * @author Ivan Rodriguez
 */
public record CompiledDraft(String agentName, AgentSpec pack, List<String> issues) {

	public CompiledDraft {
		issues = (issues != null) ? List.copyOf(issues) : List.of();
	}

	public boolean hasIssues() {
		return !this.issues.isEmpty();
	}
}
