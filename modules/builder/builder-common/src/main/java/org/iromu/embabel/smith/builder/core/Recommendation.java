/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

public record Recommendation(Candidate chosen, Candidate single, Candidate agentsPack, String agentsPackNote) {

	public static Recommendation choose(Candidate single, Candidate agentsPack, String agentsPackNote) {
		return new Recommendation(CandidateRecommender.recommend(single, agentsPack), single, agentsPack,
				agentsPackNote);
	}

	/** The shape of the candidate the build publishes. */
	public CandidateShape shape() {
		return this.chosen.shape();
	}

	/** The score of the candidate the build publishes. */
	public Double score() {
		return this.chosen.score();
	}

	/** Why this candidate and not the other, for the build report. */
	public String reason() {
		String reason = CandidateRecommender.reason(this.single, this.agentsPack, this.chosen);
		if (this.agentsPackNote != null && !this.agentsPackNote.isBlank()) {
			return reason + " (" + this.agentsPackNote + ")";
		}
		return reason;
	}

	/**
	 * The candidate that was not chosen, for a report that shows what the build weighed.
	 * @return the runner-up, or {@code null} when there was only one candidate
	 */
	public Candidate runnerUp() {
		if (this.agentsPack == null) {
			return null;
		}
		return (this.chosen == this.agentsPack) ? this.single : this.agentsPack;
	}
}
