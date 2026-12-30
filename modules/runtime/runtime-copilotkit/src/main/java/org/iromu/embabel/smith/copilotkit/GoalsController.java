/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.copilotkit;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.core.LifecycleSidecar;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.runtime.core.TrustTierPolicy;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// What this deployment offers the chat: /api/goals names the goals a run would accept,
// /api/suggestions dresses the same offers for the welcome screen. Same origin as the
// page, so no cross-origin configuration exists anywhere.
@RestController
public class GoalsController {

	private final TrustTierPolicy tierPolicy = new TrustTierPolicy();

	private final String sourceUri;

	private final TrustTier tier;

	// Only a successful read is cached, and never in the constructor: see offers().
	private volatile List<GoalOffer> cachedOffers;

	public GoalsController(EmbabelSmithProperties settings) {
		this.sourceUri = settings.sourceOr("");
		this.tier = TrustTier.valueOf(settings.trustTierOr("HIGH").toUpperCase(Locale.ROOT));
	}

	// Offers only what a run would accept: the same lifecycle and tier checks a run
	// applies.
	@GetMapping("/api/goals")
	public List<String> goals() {
		return offers().stream().map(GoalOffer::name).toList();
	}

	// One suggestion per offered goal: the spec's own sample input when it declares
	// one — a realistic request the engine's Ranker matches to the goal the spec
	// dresses. A spec without one falls back to its dressed goal name and description.
	@GetMapping("/api/suggestions")
	public List<GoalSuggestion> suggestions() {
		return offers().stream().map((offer) -> {
			var sample = offer.sampleInput();
			if (sample != null && !sample.isBlank()) {
				return new GoalSuggestion(sample, sample);
			}
			var title = titleOf(offer.name());
			var message = (offer.description() != null && !offer.description().isBlank()) ? offer.description() : title;
			return new GoalSuggestion(title, message);
		}).toList();
	}

	private List<GoalOffer> offers() {
		List<GoalOffer> offers = this.cachedOffers;
		if (offers == null) {
			offers = readOffers();
			this.cachedOffers = offers;
		}
		return offers;
	}

	private List<GoalOffer> readOffers() {
		AgentSpecReader reader = new AgentSpecReader();
		List<GoalOffer> offers = new ArrayList<>();
		try {
			ResolvedSpecSource source = SpecSource.parse(this.sourceUri).resolve();
			for (ResolvedSpec resolvedSpec : source.specs()) {
				// The exclusion RuntimeCore.ingest applies before a spec is ever read.
				if (LifecycleSidecar.retired(resolvedSpec.root())) {
					continue;
				}
				AgentSpec spec = reader.read(resolvedSpec.root());
				if (this.tierPolicy.declaredToolGroups(spec).stream().allMatch(this.tier::allows)) {
					var manifest = spec.manifest();
					var sample = (manifest != null) ? manifest.sampleInput() : null;
					offers.add(new GoalOffer(spec.goal().name(), spec.goal().description(), sample));
				}
			}
			return List.copyOf(offers);
		}
		catch (IOException | RuntimeException ex) {
			throw new IllegalStateException("Cannot read the spec source '" + this.sourceUri + "' to offer the goals",
					ex);
		}
	}

	// topicBriefProduced reads as a pill label, not as an identifier.
	private static String titleOf(String goalName) {
		var spaced = goalName.replaceAll("(?<!^)(?=[A-Z])", " ");
		return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
	}

	record GoalOffer(String name, String description, String sampleInput) {
	}

	public record GoalSuggestion(String title, String message) {
	}

}
