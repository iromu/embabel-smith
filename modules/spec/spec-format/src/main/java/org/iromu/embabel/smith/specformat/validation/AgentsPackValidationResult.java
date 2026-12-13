/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.validation;

import java.util.List;

/**
 * The outcome of validating an agents-pack — findings, shared types, connectivity, and
 * any dependency cycle.
 *
 * @author Ivan Rodriguez
 */
public record AgentsPackValidationResult(List<String> issues, int sharedTypes, boolean connected, List<String> cycle) {

	public AgentsPackValidationResult {
		issues = (issues != null) ? List.copyOf(issues) : List.of();
		cycle = (cycle != null) ? List.copyOf(cycle) : List.of();
	}

	public boolean isValid() {
		return this.issues.isEmpty();
	}

	/** The agents-pack has agents that depend on each other's outputs. */
	public boolean hasCycle() {
		return !this.cycle.isEmpty();
	}
}
