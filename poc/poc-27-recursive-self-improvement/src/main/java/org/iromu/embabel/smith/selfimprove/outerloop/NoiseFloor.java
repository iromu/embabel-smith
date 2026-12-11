/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.outerloop;

import java.nio.file.Path;

import org.iromu.embabel.smith.selfimprove.referee.Referee;

/**
 * The smallest score difference this benchmark cannot tell apart from noise, and whether
 * it was measured or handed in.
 *
 * @author Ivan Rodriguez
 */
public record NoiseFloor(double delta, String source, boolean measured) {

	/**
	 * A floor read from the recorded artifact.
	 * @param delta the measured minimum detectable move
	 * @param artifact the file it was read from
	 * @return the floor, marked measured.
	 */
	public static NoiseFloor measured(double delta, Path artifact) {
		return new NoiseFloor(checked(delta), "read from " + artifact, true);
	}

	/**
	 * A floor supplied by the caller instead of measured from repeated runs.
	 * @param delta the minimum score move to require
	 * @param why the caller's reason for having to supply it
	 * @return the floor, marked not measured.
	 */
	public static NoiseFloor injected(double delta, String why) {
		return new NoiseFloor(checked(delta), "injected, not measured: " + why, false);
	}

	/**
	 * The artifact a measured floor is expected to come from, named where the referee
	 * names it rather than restated here.
	 * @return the recorded-noise-floor path.
	 */
	public static Path recordedArtifact() {
		return Referee.NOISE_FLOOR;
	}

	/**
	 * One-line form for the run report.
	 * @return the threshold and its provenance.
	 */
	public String describe() {
		return String.format("%.3f", this.delta) + " (" + this.source + ")";
	}

	private static double checked(double delta) {
		if (delta < 0.0 || delta >= 1.0) {
			throw new IllegalArgumentException("Noise floor must be in [0, 1), got " + delta);
		}
		return delta;
	}

}
