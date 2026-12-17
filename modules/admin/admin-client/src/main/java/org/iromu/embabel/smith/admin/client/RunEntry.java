/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.client;

import java.time.Instant;

/**
 * One listed run: its identifier, the goal it ran, its status, and when it started. A
 * live run's start is its creation event's time; a refused run's or a run seeded from an
 * earlier boot's is the trace record's time, because the trace contract carries no start
 * time. A refused run carries the refusal reason.
 *
 * @author Ivan Rodriguez
 */
public record RunEntry(String runId, String goal, RunStatus status, Instant startedAt, String refusalReason) {

	public RunEntry withStatus(RunStatus status) {
		return new RunEntry(this.runId, this.goal, status, this.startedAt, this.refusalReason);
	}

	public RunEntry withGoal(String goal) {
		return new RunEntry(this.runId, goal, this.status, this.startedAt, this.refusalReason);
	}

}
