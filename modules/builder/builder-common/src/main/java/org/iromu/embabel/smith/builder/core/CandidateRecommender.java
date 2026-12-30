/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

public final class CandidateRecommender {

	private CandidateRecommender() {
	}

	public static Candidate recommend(Candidate single, Candidate process) {
		boolean processWins = process != null && process.valid() && process.score() != null && single.score() != null
				&& process.score() > single.score();
		return processWins ? process : single;
	}

	public static String reason(Candidate single, Candidate process, Candidate chosen) {
		if (chosen.shape() == CandidateShape.MULTI_AGENT) {
			return "multi-agent specification out-scored the single-agent spec (" + format(process.score()) + " vs "
					+ format(single.score()) + ")";
		}
		if (process == null) {
			return chosen.shape().label() + " chosen; the model produced no multi-agent specification candidate";
		}
		if (!process.valid()) {
			return chosen.shape().label() + " chosen; the multi-agent specification '" + process.name()
					+ "' did not validate";
		}
		if (process.score() != null && process.score().equals(single.score())) {
			return chosen.shape().label() + " chosen on the tie-break (" + format(single.score()) + " each)";
		}
		return chosen.shape().label() + " chosen; " + format(single.score()) + " vs " + format(process.score())
				+ " for the multi-agent specification";
	}

	private static String format(Double score) {
		return (null != score) ? String.format("%.3f", score) : "not scored";
	}

}
