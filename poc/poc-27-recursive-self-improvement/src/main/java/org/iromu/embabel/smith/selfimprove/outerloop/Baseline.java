/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.outerloop;

import java.nio.file.Path;

import org.iromu.embabel.smith.selfimprove.referee.Referee;

/**
 * The pass-rate generation 1 is measured against, and whether that number was measured or
 * handed in.
 *
 * @author Ivan Rodriguez
 */
public record Baseline(double passRate, String source, boolean measured) {

	/**
	 * A baseline read from the recorded artifact.
	 * @param passRate the recorded pass-rate
	 * @param artifact the file it was read from
	 * @return the baseline, marked measured.
	 */
	public static Baseline recorded(double passRate, Path artifact) {
		return new Baseline(passRate, "read from " + artifact, true);
	}

	/**
	 * The artifact a measured baseline is expected to come from, named where the referee
	 * names it rather than restated here.
	 * @return the recorded-baseline path.
	 */
	public static Path recordedArtifact() {
		return Referee.BASELINE;
	}

	/**
	 * A baseline supplied by the caller instead of read from evidence. Valid for driving
	 * the loop's machinery; not valid for claiming an improvement, and the run report
	 * says which of the two it was.
	 * @param passRate the pass-rate to beat
	 * @param why the caller's reason for having to supply it
	 * @return the baseline, marked not measured.
	 */
	public static Baseline injected(double passRate, String why) {
		return new Baseline(passRate, "injected, not measured: " + why, false);
	}

	/**
	 * One-line form for the run report.
	 * @return the pass-rate and its provenance.
	 */
	public String describe() {
		return String.format("%.3f", this.passRate) + " (" + this.source + ")";
	}

}
