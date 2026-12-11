/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.innerloop;

import org.iromu.embabel.smith.common.trace.TraceRecord;

/**
 * One line of the frozen labelled corpus: the trace, the human label it is scored
 * against, and the pack-side facts.
 *
 * @author Ivan Rodriguez
 */
public record TraceCase(String runId, TraceRecord trace, String label, String labelReason, SpecContext specContext) {

	/** The label that says a line is a genuine defect. */
	public static final String DEFECT = "defect";

	/** The label that says a line is not. */
	public static final String NOT_DEFECT = "not_defect";

	/**
	 * Whether the human answer for this line is "defect".
	 * @return true when the label is {@code defect}
	 */
	public boolean labelledDefect() {
		return DEFECT.equals(this.label);
	}

	/**
	 * The pack-side facts two of the three triggers need.
	 *
	 * @author Ivan Rodriguez
	 */
	public record SpecContext(String sidecarContentHash, Double baselinePassRate, Double reevalPassRate) {
	}

}
