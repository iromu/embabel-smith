/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.iromu.embabel.smith.runtime.core.LifecycleSidecar;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.runtime.core.TrustTierPolicy;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;

// Mirrors the run's admission checks: retired packs are excluded, and the tier gate is
// source-wide — one tier-refused pack refuses every run of the source, so no goal is offered.
final class TuiGoalListing {

	private static final TrustTierPolicy TIER_POLICY = new TrustTierPolicy();

	List<RunnableGoal> list(String sourceUri, TrustTier tier) {
		AgentSpecReader reader = new AgentSpecReader();
		try {
			ResolvedSpecSource source = SpecSource.parse(sourceUri).resolve();
			List<AgentSpec> specs = new ArrayList<>();
			for (ResolvedSpec pack : source.packs()) {
				if (LifecycleSidecar.retired(pack.root())) {
					continue;
				}
				specs.add(reader.read(pack.root()));
			}
			if (!TIER_POLICY.violations(specs, tier).isEmpty()) {
				return List.of();
			}
			return specs.stream().map((spec) -> new RunnableGoal(spec.goal().name(), requiresInput(spec))).toList();
		}
		catch (IOException | RuntimeException ex) {
			throw new IllegalStateException("Cannot read the spec source '" + sourceUri + "' to list its goals", ex);
		}
	}

	// UserInput is the type the run's input binds to.
	private static boolean requiresInput(AgentSpec spec) {
		return spec.steps()
			.stream()
			.flatMap((step) -> step.inputTypeNames().stream())
			.anyMatch("UserInput"::equalsIgnoreCase);
	}

	record RunnableGoal(String name, boolean requiresInput) {
	}

}
