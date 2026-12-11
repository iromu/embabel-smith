/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.referee;

import java.util.List;

/**
 * What the referee recorded about one candidate: the gate's score and the frozen set's
 * full check.
 *
 * @author Ivan Rodriguez
 */
public record RefereeReport(String candidate, boolean gated, String gateStage, List<String> gateReasons,
		Double gateScore, double frozenScore, List<String> frozenFailedTaskIds, List<String> scoredTaskIds,
		List<String> excludedProposedTaskIds) {

	public RefereeReport {
		gateReasons = List.copyOf(gateReasons);
		frozenFailedTaskIds = List.copyOf(frozenFailedTaskIds);
		scoredTaskIds = List.copyOf(scoredTaskIds);
		excludedProposedTaskIds = List.copyOf(excludedProposedTaskIds);
	}

}
