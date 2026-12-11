/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.retrieval.gliner;

import java.util.List;
import java.util.Map;

import org.iromu.embabel.smith.retrieval.LexicalSimilarity;
import org.iromu.embabel.smith.retrieval.SpecEntry;

/**
 * The POC 8 lexical baseline exposed as a {@link SpecSelector}: argmax over word
 * term-frequency cosine similarity. Reused verbatim from POC 8 (via
 * {@link LexicalSimilarity}) so the POC 17 three-method comparison is apples-to-apples
 * with POC 12.
 *
 * @author Ivan Rodriguez
 */
public final class LexicalSelector implements SpecSelector {

	@Override
	public String select(String query, List<SpecEntry> candidates) {
		if (candidates.isEmpty()) {
			return null;
		}
		Map<String, Integer> queryTf = LexicalSimilarity.tf(LexicalSimilarity.tokenize(query));
		return candidates.stream()
			.max((a, b) -> Double.compare(score(queryTf, a), score(queryTf, b)))
			.map(SpecEntry::id)
			.orElse(null);
	}

	private static double score(Map<String, Integer> queryTf, SpecEntry entry) {
		String text = entry.name() + " " + entry.description();
		return LexicalSimilarity.cosine(queryTf, LexicalSimilarity.tf(LexicalSimilarity.tokenize(text)));
	}

}
