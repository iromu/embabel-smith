/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime.core;

import java.util.Set;

/**
 * The product trust tiers. Each tier allows a set of tool-group roles; a step may only
 * run under a tier whose allowlist covers the tool groups its pack declares.
 *
 * @author Ivan Rodriguez
 */
public enum TrustTier {

	/**
	 * The default tier: everything except high-trust tool groups such as {@code shell}.
	 */
	STANDARD(Set.of("search", "web", "file")),

	/** The high-trust tier: all tool groups, including {@code shell}. */
	HIGH(Set.of("*"));

	private final Set<String> allowedToolGroups;

	TrustTier(Set<String> allowedToolGroups) {
		this.allowedToolGroups = allowedToolGroups;
	}

	/**
	 * Whether this tier permits the named tool-group role.
	 * @param toolGroupRole the tool-group role to check
	 * @return whether the tier permits the role
	 */
	public boolean allows(String toolGroupRole) {
		return this.allowedToolGroups.contains("*") || this.allowedToolGroups.contains(toolGroupRole);
	}

	/**
	 * The allowlist as it is written, {@code ["*"]} for a tier that allows everything.
	 * Enforcement goes through {@link #allows(String)}, never through this; it exists
	 * because the run's posture is printed before execution, and a tier whose allowlist
	 * is only reachable one role at a time cannot be shown to a reader.
	 * @return the tool-group roles this tier allows
	 */
	public Set<String> allowedToolGroups() {
		return this.allowedToolGroups;
	}

}
