/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest.dto;

import java.util.List;

import org.iromu.embabel.smith.common.trace.TraceRecord;

public record TraceInfo(String runId, String timestamp, String sourceUri, String sourceRef, String resolvedAt,
		String pack, String goal, String input, String planner, String trustTier, List<StepInfo> steps, boolean success,
		String error, String outputExcerpt, String model) {

	/**
	 * A trace with no model attributed, for a surface that lists traces without pricing
	 * them (the Auto-improve pane's failure evidence).
	 * @param record the trace record to map.
	 * @return the trace, with a null model.
	 */
	public static TraceInfo of(TraceRecord record) {
		return of(record, null);
	}

	public static TraceInfo of(TraceRecord record, String model) {
		TraceRecord.SourceRef source = record.source();
		TraceRecord.PackRef pack = record.pack();
		List<StepInfo> steps = record.steps().stream().map(StepInfo::of).toList();
		return new TraceInfo(record.runId(), record.timestamp().toString(), (source != null) ? source.uri() : null,
				(source != null) ? source.ref() : null, (source != null) ? source.resolvedAt() : null,
				(pack != null) ? pack.name() : null, record.goal(), record.input(), record.planner(),
				record.trustTier(), steps, record.success(), record.error(), record.outputExcerpt(), model);
	}
}
