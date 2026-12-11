/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.outerloop;

import java.nio.file.Path;
import java.util.List;

/**
 * What an outer-loop run leaves behind: a report per generation, its cost, and what it
 * stopped at.
 *
 * @author Ivan Rodriguez
 */
public record OuterRun(List<GenerationReport> generations, Archive archive, SelectionCurves.Curves curves,
		RunOutcome outcome, int modelCalls, Budget budget, String stopReason, List<String> notMeasured,
		Baseline baseline, NoiseFloor floor, List<String> heldIds, Path recordFile) {

	/**
	 * The run report, as the run states it.
	 * @return the report text.
	 */
	public String describe() {
		List<VariantRecord> records = this.archive.all();
		StringBuilder out = new StringBuilder();
		out.append("outer loop: ")
			.append(this.generations.size())
			.append(" generation(s) scored, ")
			.append(records.size())
			.append(" variants, ")
			.append(this.modelCalls)
			.append(" model calls spent against a declared budget of ")
			.append(this.budget.describe())
			.append(System.lineSeparator());
		out.append("baseline ")
			.append(this.baseline.describe())
			.append(", noise floor ")
			.append(this.floor.describe())
			.append(System.lineSeparator());
		for (GenerationReport generation : this.generations) {
			out.append(generation.describe()).append(System.lineSeparator());
		}
		for (VariantRecord record : records) {
			out.append("  ").append(record.describe()).append(System.lineSeparator());
		}
		out.append(this.curves.describe()).append(System.lineSeparator());
		out.append("held for approval: ").append(this.heldIds).append(System.lineSeparator());
		out.append("stopped: ").append(this.stopReason).append(System.lineSeparator());
		if (!this.notMeasured.isEmpty()) {
			out.append("not measured:").append(System.lineSeparator());
			for (String gap : this.notMeasured) {
				out.append("  - ").append(gap).append(System.lineSeparator());
			}
		}
		out.append(this.outcome.statement());
		return out.toString();
	}

}
