/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.ui;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import org.iromu.embabel.smith.lifecycle.LifecycleState;
import org.iromu.embabel.smith.retrieval.SpecEntry;
import org.iromu.embabel.smith.retrieval.scale.LexicalScorer;
import org.iromu.embabel.smith.retrieval.scale.ScaleSpecRegistry;
import org.iromu.embabel.smith.retrieval.scale.SpecScorer;
import org.iromu.embabel.smith.ui.dto.RetrieveRequest;
import org.iromu.embabel.smith.ui.dto.RetrieveResponse;
import org.iromu.embabel.smith.ui.dto.RetrieveResult;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The retrieval pane behind the canvas (POC 15).
 *
 * @author Ivan Rodriguez
 */
@RestController
public class RetrievalController {

	private final ScaleSpecRegistry registry;

	private final SpecScorer scorer;

	private final String scorerName;

	private final SpecCuration curation;

	/**
	 * Offline default: the POC 8 lexical scorer over the catalog.
	 * @param catalog the spec catalog to build the registry from.
	 * @param curation the library curation applied to ranked results.
	 */
	@Autowired
	public RetrievalController(SpecCatalog catalog, SpecCuration curation) {
		this(catalog, curation, new LexicalScorer(), "lexical");
	}

	/**
	 * Pluggable scorer — the seam POC 20's real {@code EmbeddingService} drops into.
	 * @param catalog the spec catalog to build the registry from.
	 * @param curation the library curation applied to ranked results.
	 * @param scorer the relevance scorer used for ranking.
	 * @param scorerName the scorer name reported in responses.
	 */
	public RetrievalController(SpecCatalog catalog, SpecCuration curation, SpecScorer scorer, String scorerName) {
		this.scorer = scorer;
		this.scorerName = scorerName;
		this.curation = curation;
		this.registry = new ScaleSpecRegistry(catalog.retrievalEntries(), scorer);
	}

	/**
	 * Rank the catalog by relevance to the query, curate it, and return the top-k with
	 * scores.
	 * @param request the retrieval request (query and k).
	 * @return the ranked, curated top-k results.
	 */
	@PostMapping("/api/retrieve")
	public RetrieveResponse retrieve(@RequestBody RetrieveRequest request) {
		String query = (request.query() == null) ? "" : request.query();
		int k = request.kOrDefault();
		List<RetrieveResult> results = this.registry.retrieve(query, this.registry.size())
			.stream()
			.map((e) -> curated(query, e))
			.filter(Objects::nonNull)
			.sorted(Comparator.comparingDouble(RetrieveResult::score).reversed())
			.limit(k)
			.toList();
		return new RetrieveResponse(this.scorerName, results);
	}

	/**
	 * Curate one ranked hit: drop it if its spec is retired, otherwise de-rank it if
	 * degraded and stamp its lifecycle state. Returns null for a retired (out-of-library)
	 * spec.
	 * @param query the natural-language query being ranked against.
	 * @param e the ranked catalog entry to curate.
	 * @return the curated result, or null when the spec is retired.
	 */
	private RetrieveResult curated(String query, SpecEntry e) {
		LifecycleState state = this.curation.currentState(e.name());
		if (!this.curation.surfaced(state)) {
			return null;
		}
		double adjusted = round4(this.scorer.score(query, e) * this.curation.deRankFactor(state));
		return new RetrieveResult(e.name(), e.description(), adjusted, e.outputType(), state.name());
	}

	private static double round4(double v) {
		return Math.round(v * 10000.0) / 10000.0;
	}

}
