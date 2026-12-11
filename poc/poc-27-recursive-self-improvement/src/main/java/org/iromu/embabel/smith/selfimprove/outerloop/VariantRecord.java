/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.outerloop;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One scored variant, as the archive keeps it: what it scored, what it descended from,
 * and what it cost.
 *
 * @author Ivan Rodriguez
 */
public record VariantRecord(int generation, String variantId, String parentVariantId, String improverId,
		String operator, boolean gated, String gateStage, Double gateScore, double frozenScore, Improvement improvement,
		int modelCalls, long durationMillis) {

	/**
	 * The record as a flat map, for the JSONL the run writes.
	 * @return the fields, in report order.
	 */
	public Map<String, Object> asMap() {
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("generation", this.generation);
		out.put("variantId", this.variantId);
		out.put("parentVariantId", this.parentVariantId);
		out.put("improverId", this.improverId);
		out.put("operator", this.operator);
		out.put("gated", this.gated);
		out.put("gateStage", this.gateStage);
		out.put("gateScore", this.gateScore);
		out.put("frozenScore", this.frozenScore);
		out.put("delta", this.improvement.delta());
		out.put("verdict", this.improvement.verdict());
		out.put("modelCalls", this.modelCalls);
		out.put("durationMillis", this.durationMillis);
		return out;
	}

	/**
	 * One-line form for the run report.
	 * @return the variant, its score, its parent and its cost.
	 */
	public String describe() {
		return "g%d %-42s frozen=%.3f %s parent=%s calls=%d gate=%s".formatted(this.generation, this.variantId,
				this.frozenScore, this.improvement.verdict(), this.parentVariantId, this.modelCalls, this.gateStage);
	}

}
