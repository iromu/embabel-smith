/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

public interface AgentSpecGenerator {

	/**
	 * Generates a draft spec from a description.
	 * @param description the natural-language description to generate from.
	 * @return the draft, its name, and any issues the generator surfaced for review.
	 */
	CompiledDraft generate(String description);

	// The default ignores the model, so an offline fake that answers for the configured
	// model keeps working.
	default CompiledDraft generate(String description, String model) {
		return generate(description);
	}

}
