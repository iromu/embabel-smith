/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import io.a2a.spec.AgentSkill;
import org.iromu.embabel.smith.runtime.core.LifecycleSidecar;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.runtime.core.TrustTierPolicy;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;

// The card's skill list, derived from the configured source: the card and the run gate
// cannot disagree, so the list offers exactly what a run would accept — retired specs
// excluded, the tier gate applied.
public class A2uiSourceSkills {

	/** The only content mode a no-code spec declares, and the one the library passes. */
	private static final String JSON_MODE = "application/json";

	private final TrustTierPolicy tierPolicy = new TrustTierPolicy();

	private final String sourceUri;

	private final TrustTier tier;

	private volatile List<AgentSkill> cached;

	public A2uiSourceSkills(String sourceUri, TrustTier tier) {
		this.sourceUri = sourceUri;
		this.tier = tier;
	}

	// Read once, lazily: SpecSource.resolve() re-clones a git: source per call; failures
	// are not cached.
	public List<AgentSkill> skills() {
		List<AgentSkill> skills = this.cached;
		if (skills == null) {
			skills = read();
			this.cached = skills;
		}
		return skills;
	}

	private List<AgentSkill> read() {
		AgentSpecReader reader = new AgentSpecReader();
		List<AgentSkill> skills = new ArrayList<>();
		try {
			ResolvedSpecSource source = SpecSource.parse(this.sourceUri).resolve();
			for (ResolvedSpec resolvedSpec : source.specs()) {
				// The exclusion RuntimeCore.ingest applies before a spec is ever read.
				if (LifecycleSidecar.retired(resolvedSpec.root())) {
					continue;
				}
				AgentSpec spec = reader.read(resolvedSpec.root());
				if (this.tierPolicy.declaredToolGroups(spec).stream().allMatch(this.tier::allows)) {
					skills.add(skill(spec));
				}
			}
			return List.copyOf(skills);
		}
		catch (IOException | RuntimeException ex) {
			throw new IllegalStateException(
					"Cannot read the spec source '" + this.sourceUri + "' to build the agent card's skill list", ex);
		}
	}

	// tags and examples stay empty: goal.yml declares neither, and the SDK asserts
	// non-null, not non-empty.
	private static AgentSkill skill(AgentSpec spec) {
		String goal = spec.goal().name();
		return new AgentSkill(goal, goal, spec.goal().description(), List.of(), List.of(), List.of(JSON_MODE),
				List.of(JSON_MODE), null);
	}

}
