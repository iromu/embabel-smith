/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.retrieval.gliner;

import java.util.List;

import org.iromu.embabel.smith.retrieval.SpecEntry;

/**
 * Selects the single most relevant spec from a same-typed candidate set for a task query.
 *
 * @author Ivan Rodriguez
 */
@FunctionalInterface
public interface SpecSelector {

	/**
	 * Select the top-1 spec for {@code query} from {@code candidates}.
	 * @param query the task query text
	 * @param candidates the same-typed candidate set to choose from
	 * @return the id of the top-ranked candidate, or {@code null} when {@code candidates}
	 * is empty
	 */
	String select(String query, List<SpecEntry> candidates);

}
