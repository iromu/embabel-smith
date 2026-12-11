/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.lifecycle;

import java.util.ArrayList;
import java.util.List;

/**
 * The outcome of one proactive re-eval: the lifecycle transition and the two drift
 * signals.
 *
 * @author Ivan Rodriguez
 */
public record DriftReport(String spec, LifecycleState before, LifecycleState after, boolean contentDrift,
		double baselineScore, double currentScore, String recordedHash, String currentHash) {

	public boolean drifted() {
		return this.contentDrift || this.after == LifecycleState.DEGRADED || this.after == LifecycleState.RETIRED;
	}

	public String verdict() {
		if (this.after == LifecycleState.RETIRED) {
			return String.format("RETIRED: score collapsed %.2f -> %.2f; the spec's contract is violated",
					this.baselineScore, this.currentScore);
		}
		if (this.after == LifecycleState.DEGRADED) {
			List<String> reasons = new ArrayList<>();
			if (this.contentDrift) {
				reasons.add("content changed");
			}
			if (this.currentScore < this.baselineScore) {
				reasons.add(String.format("score dropped %.2f -> %.2f", this.baselineScore, this.currentScore));
			}
			return "DEGRADED: " + String.join(", ", reasons) + "; re-evaluate before trusting it";
		}
		if (this.after == LifecycleState.ACTIVE && this.before == LifecycleState.INCUBATING) {
			return String.format("ACTIVE: baseline eval passed (%.2f); promoted from incubation", this.baselineScore);
		}
		return "STABLE: no drift; the spec matches its recorded baseline";
	}
}
