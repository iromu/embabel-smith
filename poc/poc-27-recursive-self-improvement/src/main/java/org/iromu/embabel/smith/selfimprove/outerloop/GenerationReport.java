/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.outerloop;

/**
 * What one generation produced, reported as a move rather than as a number.
 *
 * @author Ivan Rodriguez
 */
public record GenerationReport(int generation, String improverId, String derivedFrom, int scoredVariants,
		String bestVariantId, double bestScore, Improvement improvement, int modelCalls) {

	/**
	 * The generation's line in the run report.
	 * @return one line stating the move this generation made.
	 */
	public String describe() {
		String lineage = (this.derivedFrom != null) ? ", derived from " + this.derivedFrom : "";
		return "generation %d (improver %s%s): %d variants scored, best %s at %.3f, %s, %d model calls".formatted(
				this.generation, this.improverId, lineage, this.scoredVariants, this.bestVariantId, this.bestScore,
				this.improvement.describe(), this.modelCalls);
	}

}
