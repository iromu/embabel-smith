/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.cli;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.core.LifecycleSidecar;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.runtime.core.TrustTierPolicy;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;

import org.springframework.shell.core.command.annotation.Command;
import org.springframework.shell.core.command.annotation.Option;
import org.springframework.stereotype.Component;

@Component
public record EmbabelSmithCliCommands(AgentSpecRunService runService, EmbabelSmithProperties settings) {

	// Stateless, so one instance serves the record's whole life.
	private static final TrustTierPolicy TIER_POLICY = new TrustTierPolicy();

	@Command(name = "run", description = "Run an exported goal over the agent specs in a source")
	public String run(@Option(longName = "source",
			description = "Spec source URI: folder:<path> or git:<url>[#ref]; defaults to the configured source") String source,
			@Option(longName = "goal",
					description = "Goal to run; defaults to the source's single exported goal") String goal,
			@Option(longName = "input", description = "Input bound to the goal's UserInput") String input,
			@Option(longName = "planner",
					description = "Planner override; defaults to the agent specification's manifest or the platform's") String planner,
			@Option(longName = "trustTier",
					description = "Trust tier: STANDARD or HIGH; defaults to the configured tier") String trustTier) {
		var result = this.runService.run(orConfigured(source, this.settings.sourceOr("")), goal, input, planner,
				parseTier(orConfigured(trustTier, this.settings.trustTierOr("HIGH"))));
		if (!result.success()) {
			return result.error();
		}
		var notes = String.join("\n", result.notes());
		return notes.isEmpty() ? result.output() : notes + "\n\n" + result.output();
	}

	@Command(name = "goals", description = "List the goal names this deployment would accept from a source")
	public String goals(@Option(longName = "source",
			description = "Spec source URI: folder:<path> or git:<url>[#ref]; defaults to the configured source") String source) {
		var effectiveSource = orConfigured(source, this.settings.sourceOr(""));
		var goals = readGoals(effectiveSource, parseTier(this.settings.trustTierOr("HIGH")));
		return goals.isEmpty() ? "No goals exported by " + effectiveSource : String.join("\n", goals);
	}

	// The goal names the source exports, filtered by the same per-spec checks a run
	// applies — the lifecycle exclusion RuntimeCore.ingest makes before a spec is ever
	// read, and the tier predicate over the spec's declared tool groups. The source is
	// read per call, not cached: a shell session outlives the moment a source arrives.
	private List<String> readGoals(String sourceUri, TrustTier tier) {
		AgentSpecReader reader = new AgentSpecReader();
		List<String> goals = new ArrayList<>();
		try {
			ResolvedSpecSource source = SpecSource.parse(sourceUri).resolve();
			for (ResolvedSpec resolvedSpec : source.specs()) {
				if (LifecycleSidecar.retired(resolvedSpec.root())) {
					continue;
				}
				AgentSpec spec = reader.read(resolvedSpec.root());
				if (TIER_POLICY.declaredToolGroups(spec).stream().allMatch(tier::allows)) {
					goals.add(spec.goal().name());
				}
			}
			return List.copyOf(goals);
		}
		catch (IOException | RuntimeException ex) {
			throw new IllegalStateException("Cannot read the spec source '" + sourceUri + "' to list its goals", ex);
		}
	}

	private static String orConfigured(String value, String configured) {
		return (value != null && !value.isBlank()) ? value : configured;
	}

	static TrustTier parseTier(String value) {
		try {
			return TrustTier.valueOf(value.toUpperCase(Locale.ROOT));
		}
		catch (IllegalArgumentException ex) {
			throw new IllegalArgumentException("Unknown trust tier '" + value + "'; expected STANDARD or HIGH", ex);
		}
	}

}
