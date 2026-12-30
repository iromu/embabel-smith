/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

public enum CandidateShape {

	/** One agent spec covering the whole process. */
	SINGLE_AGENT("single-agent spec"),

	/** Several agent specs composed into a multi-agent specification. */
	MULTI_AGENT("multi-agent specification");

	private final String label;

	CandidateShape(String label) {
		this.label = label;
	}

	/**
	 * The name of this shape as it reads in a build report.
	 * @return the human-readable shape label
	 */
	public String label() {
		return this.label;
	}

}
