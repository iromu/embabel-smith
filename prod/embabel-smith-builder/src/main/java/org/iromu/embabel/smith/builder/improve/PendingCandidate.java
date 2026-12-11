/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.improve;

import java.util.List;

import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.security.ScanReport;
import org.iromu.embabel.smith.common.model.AgentSpec;
import org.iromu.embabel.smith.common.trace.TraceRecord;

public record PendingCandidate(String id, String spec, AgentSpec candidate, LifecycleMetadata proposedLifecycle,
		double score, double baseline, ScanReport scan, List<TraceRecord> evidence, String diffSummary) {
}
