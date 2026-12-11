/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.retrieval.embedding;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.iromu.embabel.smith.retrieval.SpecEntry;
import org.iromu.embabel.smith.retrieval.scale.SpecScorer;

/**
 * A SpecScorer backed by a real Embedder: cosine between the memoised query and spec
 * embeddings.
 *
 * @author Ivan Rodriguez
 */
public final class RealEmbeddingScorer implements SpecScorer {

	private final Embedder embedder;

	private final Map<String, float[]> queryVectors = new ConcurrentHashMap<>();

	private final Map<String, float[]> entryVectors = new ConcurrentHashMap<>();

	public RealEmbeddingScorer(Embedder embedder) {
		this.embedder = embedder;
	}

	@Override
	public double score(String query, SpecEntry entry) {
		float[] q = this.queryVectors.computeIfAbsent(query, this.embedder::embed);
		float[] e = this.entryVectors.computeIfAbsent(entry.id(), (k) -> this.embedder.embed(text(entry)));
		return EmbeddingMath.cosine(q, e);
	}

	/**
	 * The same text the lexical / dense baselines score, so the comparison is
	 * apples-to-apples.
	 * @param entry the spec whose name and description are rendered.
	 * @return the spec's name and description, space-joined.
	 */
	private static String text(SpecEntry entry) {
		return entry.name() + " " + entry.description();
	}

}
