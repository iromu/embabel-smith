/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.retrieval.remote;

import java.util.ArrayList;
import java.util.List;

import org.iromu.embabel.smith.retrieval.SpecEntry;
import org.iromu.embabel.smith.retrieval.scale.ScaleRetrievalRunner;
import org.iromu.embabel.smith.retrieval.scale.ScaleSpecLibrary;
import org.iromu.embabel.smith.retrieval.scale.ScaleSpecRegistry;
import org.iromu.embabel.smith.retrieval.scale.SpecScorer;

/**
 * Measures the scaling dimension (POC 23): embedding cost and per-query retrieval latency
 * as the library grows.
 *
 * @author Ivan Rodriguez
 */
public final class ScalingMeasurement {

	private final ScaleRetrievalRunner runner = new ScaleRetrievalRunner();

	public List<Point> sweep(RemoteEmbedder embedder, List<SpecEntry> library,
			List<ScaleSpecLibrary.QueryTarget> queries, List<Integer> sizes) {
		SpecScorer scorer = new RemoteEmbeddingScorer(embedder);
		List<Point> points = new ArrayList<>();
		for (int size : sizes) {
			List<SpecEntry> sub = library.subList(0, size);
			ScaleSpecRegistry registry = new ScaleSpecRegistry(sub, scorer);
			long t0 = System.nanoTime();
			double p1 = this.runner.precisionAt1(registry, queries);
			long indexBuildMillis = (System.nanoTime() - t0) / 1_000_000;
			double perQueryMillis = perQueryMillis(registry, queries);
			points.add(new Point(size, p1, indexBuildMillis, perQueryMillis));
		}
		return points;
	}

	/**
	 * Mean steady-state per-query retrieval latency in ms: the vectors are already
	 * cached, so each {@code retrieve} is pure-CPU cosine over the library. Warmed first,
	 * then timed over repeats.
	 * @param registry the registry to query.
	 * @param queries the queries to run.
	 * @return mean per-query retrieval latency in ms.
	 */
	private double perQueryMillis(ScaleSpecRegistry registry, List<ScaleSpecLibrary.QueryTarget> queries) {
		for (ScaleSpecLibrary.QueryTarget q : queries) {
			registry.retrieve(q.query(), 1);
		}
		int repeats = 3;
		long totalNanos = 0;
		for (int r = 0; r < repeats; r++) {
			long t0 = System.nanoTime();
			for (ScaleSpecLibrary.QueryTarget q : queries) {
				registry.retrieve(q.query(), 1);
			}
			totalNanos += System.nanoTime() - t0;
		}
		return (totalNanos / (double) repeats) / queries.size() / 1_000_000.0;
	}

	/**
	 * One point on the scaling curve.
	 *
	 * @param librarySize the library size for this point.
	 * @param precisionAt1 precision@1 on the benchmark.
	 * @param indexBuildMillis one-time index build cost in ms.
	 * @param perQueryMillis steady-state mean per-query latency in ms.
	 */
	public record Point(int librarySize, double precisionAt1, long indexBuildMillis, double perQueryMillis) {
	}

}
