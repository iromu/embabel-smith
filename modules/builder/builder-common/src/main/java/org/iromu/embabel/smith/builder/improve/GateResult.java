/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.improve;

import java.util.List;

import org.iromu.embabel.smith.builder.security.ScanReport;

public record GateResult(boolean gated, String stage, List<String> reasons, Double score, ScanReport scan) {

	/** A candidate that cleared every gate (re-eval beat the baseline). */
	public static GateResult pass(double score, ScanReport scan) {
		return new GateResult(true, null, List.of(), score, scan);
	}

	/** A candidate rejected at a named stage, with the recorded reasons. */
	public static GateResult reject(String stage, List<String> reasons, Double score, ScanReport scan) {
		return new GateResult(false, stage, List.copyOf(reasons), score, scan);
	}
}
