/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.outerloop;

/**
 * A candidate's score read as a difference against the variant it was derived from.
 *
 * @author Ivan Rodriguez
 */
public record Improvement(String variantId, String referenceVariantId, double referenceScore, double score,
		double floor) {

	/** The delta clears the floor upward. */
	public static final String IMPROVEMENT = "improvement";

	/** The delta does not clear the floor, in either direction. */
	public static final String NO_IMPROVEMENT = "no improvement";

	/** The delta clears the floor downward. */
	public static final String REGRESSION = "regression";

	/**
	 * Pairs a score against the score it is meant to be read next to.
	 * @param reference the score the candidate is compared against
	 * @param score the candidate's score
	 * @param floor the noise floor to clear
	 * @param variantId the candidate being judged
	 * @param referenceVariantId the variant the reference belongs to, or null for a
	 * baseline reference
	 * @return the paired comparison.
	 */
	public static Improvement paired(double reference, double score, NoiseFloor floor, String variantId,
			String referenceVariantId) {
		return new Improvement(variantId, referenceVariantId, reference, score, floor.delta());
	}

	/**
	 * The move this candidate made over its reference.
	 * @return score minus reference score.
	 */
	public double delta() {
		return this.score - this.referenceScore;
	}

	/**
	 * Whether the move is large enough to count. This is the judgement; the gate agrees
	 * with it by construction, because the run asks the gate to beat a baseline raised by
	 * the same floor.
	 * @return true when the delta clears the floor upward.
	 */
	public boolean accepted() {
		return delta() > this.floor;
	}

	/**
	 * The verdict in words, for the report.
	 * @return one of {@link #IMPROVEMENT}, {@link #NO_IMPROVEMENT}, {@link #REGRESSION}.
	 */
	public String verdict() {
		if (delta() > this.floor) {
			return IMPROVEMENT;
		}
		if (delta() < -this.floor) {
			return REGRESSION;
		}
		return NO_IMPROVEMENT;
	}

	/**
	 * One-line form for the per-generation report line.
	 * @return the delta, the floor and the verdict.
	 */
	public String describe() {
		return String.format("%+.3f vs %+.3f floor -> %s", delta(), this.floor, verdict());
	}

}
