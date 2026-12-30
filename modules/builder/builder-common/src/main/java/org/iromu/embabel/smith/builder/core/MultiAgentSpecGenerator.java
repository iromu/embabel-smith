/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

public interface MultiAgentSpecGenerator {

	/**
	 * Generates a multi-agent specification from a description.
	 * @param description the natural-language description to decompose
	 * @return the draft spec, its name, and any issues the generator surfaced for review
	 */
	MultiAgentSpecDraft generateMultiAgentSpec(String description);

	// The default ignores the model, so an offline fake that answers for the configured
	// model keeps working.
	default MultiAgentSpecDraft generateMultiAgentSpec(String description, String model) {
		return generateMultiAgentSpec(description);
	}

}
