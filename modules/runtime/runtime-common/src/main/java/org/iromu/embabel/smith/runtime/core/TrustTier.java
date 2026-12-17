/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.Set;

public enum TrustTier {

	/**
	 * The conservative tier: everything except high-trust tool groups such as
	 * {@code shell}.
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

	// For display only — enforcement goes through allows(String), never through this.
	public Set<String> allowedToolGroups() {
		return this.allowedToolGroups;
	}

}
