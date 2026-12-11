/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.retrieval;

import java.util.Comparator;
import java.util.List;

/**
 * A minimal SpecRegistry: an in-memory index over SpecEntry metadata.
 *
 * @author Ivan Rodriguez
 */
public class SpecRegistry {

	private final List<SpecEntry> entries;

	public SpecRegistry(List<SpecEntry> entries) {
		this.entries = List.copyOf(entries);
	}

	public int size() {
		return this.entries.size();
	}

	/**
	 * The shadowing factor: the number of specs whose types match a task needing
	 * {@code inputTypes -> outputType}. This is the candidate set a pure type-based
	 * (GOAP) router would face before any semantic narrowing.
	 * @param inputTypes the input type names the task's action consumes.
	 * @param outputType the output type name the task's action produces.
	 * @return the number of type-compatible specs.
	 */
	public int typeCompatibleCount(List<String> inputTypes, String outputType) {
		return (int) this.entries.stream()
			.filter((e) -> e.inputTypes().containsAll(inputTypes) && e.outputType().equals(outputType))
			.count();
	}

	/**
	 * The semantic pre-filter: rank specs by lexical similarity between the task and each
	 * spec's {@code name + description}, returning the top {@code k}.
	 * @param query the task query to retrieve specs for.
	 * @param k the maximum number of specs to return.
	 * @return the top-k specs ranked by lexical similarity to the query.
	 */
	public List<SpecEntry> retrieve(String query, int k) {
		List<String> queryTokens = LexicalSimilarity.tokenize(query);
		return this.entries.stream()
			.map((entry) -> new Scored(entry, score(queryTokens, entry)))
			.sorted(Comparator.comparingDouble((Scored s) -> s.score).reversed())
			.limit(Math.max(0, k))
			.map(Scored::entry)
			.toList();
	}

	private double score(List<String> queryTokens, SpecEntry entry) {
		String text = entry.name() + " " + entry.description();
		return LexicalSimilarity.cosine(LexicalSimilarity.tf(queryTokens),
				LexicalSimilarity.tf(LexicalSimilarity.tokenize(text)));
	}

	private record Scored(SpecEntry entry, double score) {
	}

}
