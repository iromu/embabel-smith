/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.improve;

import java.util.List;

import org.iromu.embabel.smith.builder.improve.PendingCandidate;
import org.iromu.embabel.smith.studio.security.ScanInfo;
import org.iromu.embabel.smith.studio.trace.TraceInfo;

public record CandidateInfo(String id, String spec, double score, double baseline, String diffSummary, ScanInfo scan,
		List<TraceInfo> evidence, String proposedState) {

	public static CandidateInfo of(PendingCandidate candidate) {
		List<TraceInfo> evidence = candidate.evidence().stream().map(TraceInfo::of).toList();
		return new CandidateInfo(candidate.id(), candidate.spec(), candidate.score(), candidate.baseline(),
				candidate.diffSummary(), (candidate.scan() != null) ? ScanInfo.of(candidate.scan()) : null, evidence,
				candidate.proposedLifecycle().state().name());
	}
}
