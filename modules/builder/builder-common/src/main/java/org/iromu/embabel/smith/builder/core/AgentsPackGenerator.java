/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

public interface AgentsPackGenerator {

	/**
	 * Generates an agents-pack from a description.
	 * @param description the natural-language description to decompose
	 * @return the draft pack, its name, and any issues the generator surfaced for review
	 */
	AgentsPackDraft generateAgentsPack(String description);

	// The default ignores the model, so an offline fake that answers for the configured
	// model keeps working.
	default AgentsPackDraft generateAgentsPack(String description, String model) {
		return generateAgentsPack(description);
	}

}
