/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.retrieval;

import java.util.ArrayList;
import java.util.List;

/**
 * The retrieval / shadowing measurement (POC 8).
 *
 * @author Ivan Rodriguez
 */
public class RetrievalRunner {

	/**
	 * The shadowing factor for a task needing {@code inputTypes -> outputType}: the count
	 * of specs a pure type-based (GOAP) router would treat as candidates before any
	 * semantic narrowing.
	 * @param registry the spec registry to count over.
	 * @param inputTypes the input type names the task's action consumes.
	 * @param outputType the output type name the task's action produces.
	 * @return the number of type-compatible specs.
	 */
	public int shadowingFactor(SpecRegistry registry, List<String> inputTypes, String outputType) {
		return registry.typeCompatibleCount(inputTypes, outputType);
	}

	/**
	 * precision@1 across a set of benchmark queries: the fraction for which the
	 * pre-filter returns the expected spec as the top hit.
	 * @param registry the spec registry to query.
	 * @param queries the benchmark queries to measure.
	 * @return the fraction of queries for which the expected spec is the top hit.
	 */
	public double precisionAt1(SpecRegistry registry, List<SampleSpecLibrary.QueryTarget> queries) {
		if (queries.isEmpty()) {
			return 0.0;
		}
		int hits = 0;
		for (SampleSpecLibrary.QueryTarget q : queries) {
			List<SpecEntry> top = registry.retrieve(q.query(), 1);
			if (!top.isEmpty() && top.get(0).id().equals(q.targetId())) {
				hits++;
			}
		}
		return (double) hits / queries.size();
	}

	public List<GrowthPoint> growthCurve(List<SpecEntry> base, List<SpecEntry> distractors, String query,
			String targetId) {
		List<SpecEntry> current = new ArrayList<>(base);
		List<GrowthPoint> points = new ArrayList<>();
		points.add(measure(current, query, targetId));
		for (SpecEntry d : distractors) {
			current.add(d);
			points.add(measure(current, query, targetId));
		}
		return points;
	}

	private GrowthPoint measure(List<SpecEntry> library, String query, String targetId) {
		SpecRegistry registry = new SpecRegistry(library);
		List<SpecEntry> top = registry.retrieve(query, 1);
		boolean hit = !top.isEmpty() && top.get(0).id().equals(targetId);
		return new GrowthPoint(library.size(), hit);
	}

	/**
	 * A point on the growth curve: library size and whether the target was retrieved
	 * first.
	 *
	 * @param librarySize the library size at this point.
	 * @param targetTop1 whether the target spec was the top-1 hit.
	 */
	public record GrowthPoint(int librarySize, boolean targetTop1) {
	}

}
