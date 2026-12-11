/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.retrieval.remote;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.iromu.embabel.smith.retrieval.SpecEntry;
import org.iromu.embabel.smith.retrieval.scale.SemanticSimilarity;
import org.iromu.embabel.smith.retrieval.scale.SpecScorer;

/**
 * A SpecScorer backed by the remote RemoteEmbedder.
 *
 * @author Ivan Rodriguez
 */
public final class RemoteEmbeddingScorer implements SpecScorer {

	private final RemoteEmbedder embedder;

	private final Map<String, double[]> queryVectors = new ConcurrentHashMap<>();

	private final Map<String, double[]> entryVectors = new ConcurrentHashMap<>();

	public RemoteEmbeddingScorer(RemoteEmbedder embedder) {
		this.embedder = embedder;
	}

	@Override
	public double score(String query, SpecEntry entry) {
		double[] q = this.queryVectors.computeIfAbsent(query, this.embedder::embed);
		double[] e = this.entryVectors.computeIfAbsent(entry.id(), (k) -> this.embedder.embed(text(entry)));
		return SemanticSimilarity.cosine(q, e);
	}

	/**
	 * The same text the lexical / dense baselines score, so the comparison is
	 * apples-to-apples.
	 * @param entry the entry to score.
	 * @return the entry's name and description.
	 */
	private static String text(SpecEntry entry) {
		return entry.name() + " " + entry.description();
	}

}
