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
	 * The distinct tool-group roles a spec's actions declare.
	 * @param spec the agent spec to inspect
	 * @return the distinct tool-group roles the spec declares
	 */
	public Set<String> declaredToolGroups(AgentSpec spec) {
		Set<String> groups = new TreeSet<>();
		spec.steps().forEach((step) -> groups.addAll(step.toolGroups()));
		return groups;
	}

	public List<Violation> violations(List<AgentSpec> specs, TrustTier tier) {
		List<Violation> violations = new ArrayList<>();
		for (AgentSpec spec : specs) {
			List<String> disallowed = declaredToolGroups(spec).stream()
				.filter((group) -> !tier.allows(group))
				.sorted()
				.toList();
			if (!disallowed.isEmpty()) {
				violations.add(new Violation(spec.name(), disallowed));
			}
		}
		return violations;
	}

	public record Violation(String specName, List<String> disallowedGroups) {
		public Violation {
			disallowedGroups = List.copyOf(disallowedGroups);
		}
	}

}
