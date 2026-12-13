/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.retrieval;

import java.util.Comparator;
import java.util.List;

public final class SpecRanker {

	private final SpecScorer scorer;

	public SpecRanker(SpecScorer scorer) {
		this.scorer = scorer;
	}

	public List<ScoredEntry> rank(String query, List<SpecEntry> entries, int k) {
		if (query == null || query.isBlank()) {
			return List.of();
		}
		return entries.stream()
			.map((entry) -> new ScoredEntry(entry, this.scorer.score(query, entry)))
			.sorted(Comparator.comparingDouble(ScoredEntry::score).reversed())
			.limit(Math.max(0, k))
			.toList();
	}

	/**
	 * One ranked hit: the entry and the score the scorer gave it.
	 *
	 * @param entry the ranked index entry.
	 * @param score the scorer's relevance score for it.
	 * @author Ivan Rodriguez
	 */
	public record ScoredEntry(SpecEntry entry, double score) {
	}

}
