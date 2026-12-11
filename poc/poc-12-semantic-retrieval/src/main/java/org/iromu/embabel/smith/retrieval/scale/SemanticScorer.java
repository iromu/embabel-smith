/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.retrieval.scale;

import org.iromu.embabel.smith.retrieval.SpecEntry;

/**
 * The dense retriever: cosine over feature-hashing char/word n-gram embeddings. The
 * comparison arm in POC 12 — the offline stand-in for a real embedding backend.
 *
 * @author Ivan Rodriguez
 */
public final class SemanticScorer implements SpecScorer {

	@Override
	public double score(String query, SpecEntry entry) {
		String text = entry.name() + " " + entry.description();
		return SemanticSimilarity.cosine(SemanticSimilarity.embed(query), SemanticSimilarity.embed(text));
	}

}
