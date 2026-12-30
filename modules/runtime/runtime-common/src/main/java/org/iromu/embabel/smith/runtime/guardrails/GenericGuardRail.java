/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.util.List;

import com.embabel.agent.core.Blackboard;
import com.embabel.common.core.validation.ValidationResult;

/**
 * Generic guardrail for custom checks not covered by the specific concern types.
 *
 * <p>
 * Built reflectively by the platform's registry: no-arg constructor, nothing injectable.
 * Generic checks are configured via system properties or environment variables; this rail
 * flags nothing until they are wired.
 */
public final class GenericGuardRail extends AbstractReplyGuardRail {

	@Override
	public String getName() {
		return "generic";
	}

	@Override
	public String getDescription() {
		return "Generic guardrail for custom checks not covered by specific concern types";
	}

	@Override
	public ValidationResult validate(String output, Blackboard blackboard) {
		// No generic rules are configured yet, so the rail passes rather than guessing.
		return new ValidationResult(true, List.of());
	}

}
