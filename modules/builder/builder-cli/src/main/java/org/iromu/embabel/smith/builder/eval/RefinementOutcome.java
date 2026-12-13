/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.AgentSpec;

public record RefinementOutcome(AgentSpec pack, double score, int refinementCount, List<String> failingTasks,
		boolean passed) {
}
