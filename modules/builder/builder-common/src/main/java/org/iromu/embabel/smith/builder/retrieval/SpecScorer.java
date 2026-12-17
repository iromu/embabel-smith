/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.retrieval;

// Deliberately one method with no selector property: a denser scorer is a latency
// decision; the curation in RetrievalCuration is what fixes shadowing.
@FunctionalInterface
public interface SpecScorer {

	/**
	 * A relevance score for {@code entry} against {@code query}; higher is more relevant.
	 * @param query the task query.
	 * @param entry the pack entry to score.
	 * @return the relevance score; higher is more relevant.
	 */
	double score(String query, SpecEntry entry);

}
