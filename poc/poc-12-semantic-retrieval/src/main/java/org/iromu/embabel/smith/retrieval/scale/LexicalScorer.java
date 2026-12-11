/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.retrieval.scale;

import org.iromu.embabel.smith.retrieval.LexicalSimilarity;
import org.iromu.embabel.smith.retrieval.SpecEntry;

/**
 * The POC 8 baseline: cosine over word term-frequency vectors. Exact whole-word overlap
 * only — the "lexical" retriever the literature says degrades as same-typed specs
 * accumulate. Reused verbatim from POC 8 so the comparison is apples-to-apples.
 *
 * @author Ivan Rodriguez
 */
public final class LexicalScorer implements SpecScorer {

	@Override
	public double score(String query, SpecEntry entry) {
		String text = entry.name() + " " + entry.description();
		return LexicalSimilarity.cosine(LexicalSimilarity.tf(LexicalSimilarity.tokenize(query)),
				LexicalSimilarity.tf(LexicalSimilarity.tokenize(text)));
	}

}
