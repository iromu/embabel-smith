/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.common.trace;

import java.time.Instant;
import java.util.List;

/**
 * One trace record per run, appended to the JSONL trace store.
 *
 * @author Ivan Rodriguez
 */
public record TraceRecord(String runId, Instant timestamp, SourceRef source, PackRef pack, String goal, String input,
		String planner, String trustTier, List<StepRecord> steps, boolean success, String error, String outputExcerpt) {

	public record SourceRef(String uri, String ref, String resolvedAt) {
	}

	public record PackRef(String name, String contentHash) {
	}

	/**
	 * One executed step: name, status ({@code completed}/{@code failed}), duration,
	 * output excerpt.
	 *
	 * @param name the action step name
	 * @param status {@code completed} or {@code failed}
	 * @param durationMs the step duration in milliseconds
	 * @param outputExcerpt an excerpt of the step's output
	 */
	public record StepRecord(String name, String status, long durationMs, String outputExcerpt) {
	}
}
