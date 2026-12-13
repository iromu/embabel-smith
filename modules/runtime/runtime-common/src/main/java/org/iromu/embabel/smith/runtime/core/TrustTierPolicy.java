/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.iromu.embabel.smith.specformat.model.AgentSpec;

public class TrustTierPolicy {

	/**
	 * The distinct tool-group roles a pack's actions declare.
	 * @param pack the agent spec to inspect
	 * @return the distinct tool-group roles the pack declares
	 */
	public Set<String> declaredToolGroups(AgentSpec pack) {
		Set<String> groups = new TreeSet<>();
		pack.steps().forEach((step) -> groups.addAll(step.toolGroups()));
		return groups;
	}

	public List<Violation> violations(List<AgentSpec> packs, TrustTier tier) {
		List<Violation> violations = new ArrayList<>();
		for (AgentSpec pack : packs) {
			List<String> disallowed = declaredToolGroups(pack).stream()
				.filter((group) -> !tier.allows(group))
				.sorted()
				.toList();
			if (!disallowed.isEmpty()) {
				violations.add(new Violation(pack.name(), disallowed));
			}
		}
		return violations;
	}

	public record Violation(String packName, List<String> disallowedGroups) {
		public Violation {
			disallowedGroups = List.copyOf(disallowedGroups);
		}
	}

}
