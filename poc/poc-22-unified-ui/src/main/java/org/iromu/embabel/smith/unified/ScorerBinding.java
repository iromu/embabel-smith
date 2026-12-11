/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.unified;

import org.iromu.embabel.smith.retrieval.scale.SpecScorer;

/**
 * The active retrieval scorer and its display name.
 *
 * @author Ivan Rodriguez
 */
public record ScorerBinding(SpecScorer scorer, String name) {
}
