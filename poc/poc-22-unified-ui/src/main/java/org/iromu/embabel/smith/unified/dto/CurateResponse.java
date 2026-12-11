/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.unified.dto;

import org.iromu.embabel.smith.lifecycle.DriftReport;

/**
 * The result of a lifecycle re-eval (POC 18).
 *
 * @author Ivan Rodriguez
 */
public record CurateResponse(String error, String specName, String before, String after, boolean contentDrift,
		double baselineScore, double currentScore, String verdict, boolean surfaced) {

	public static CurateResponse error(String error) {
		return new CurateResponse(error, null, null, null, false, 0.0, 0.0, null, false);
	}

	public static CurateResponse from(String specName, DriftReport report, boolean surfaced) {
		return new CurateResponse(null, specName, report.before().name(), report.after().name(), report.contentDrift(),
				round4(report.baselineScore()), round4(report.currentScore()), report.verdict(), surfaced);
	}

	private static double round4(double v) {
		return Math.round(v * 10000.0) / 10000.0;
	}
}
