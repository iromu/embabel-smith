/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.AgentSpec;

public record ValidatedDraft(AgentSpec pack, boolean valid, List<String> issues) {

	public ValidatedDraft {
		issues = (issues != null) ? List.copyOf(issues) : List.of();
	}
}
