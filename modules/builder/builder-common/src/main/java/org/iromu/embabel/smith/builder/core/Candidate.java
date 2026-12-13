/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

public record Candidate(CandidateShape shape, String name, boolean valid, Double score) {

	public static Candidate singleAgent(String name, double score) {
		return new Candidate(CandidateShape.SINGLE_AGENT, name, true, score);
	}

	public static Candidate multiAgent(String name, boolean valid, Double score) {
		return new Candidate(CandidateShape.MULTI_AGENT, name, valid, score);
	}
}
