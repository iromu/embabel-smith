/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;

public record MultiAgentSpecDraft(String processName, MultiAgentSpec process, List<String> issues) {

	public MultiAgentSpecDraft {
		issues = (issues != null) ? List.copyOf(issues) : List.of();
	}

	public boolean hasIssues() {
		return !this.issues.isEmpty();
	}
}
