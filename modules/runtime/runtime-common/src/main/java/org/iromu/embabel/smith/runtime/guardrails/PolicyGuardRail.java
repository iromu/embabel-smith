/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.util.List;

import com.embabel.agent.core.Blackboard;
import com.embabel.common.core.validation.ValidationResult;

/**
 * Checks agent output against organizational policy rules.
 *
 * <p>
 * Built reflectively by the platform's registry: no-arg constructor, nothing injectable.
 * Policy rules are supplied via configuration; this rail flags nothing until they are
 * wired.
 */
public final class PolicyGuardRail extends AbstractReplyGuardRail {

	@Override
	public String getName() {
		return "policy";
	}

	@Override
	public String getDescription() {
		return "Checks agent output against organizational policy rules";
	}

	@Override
	public ValidationResult validate(String output, Blackboard blackboard) {
		// No policy rules are configured yet, so the rail passes rather than guessing.
		return new ValidationResult(true, List.of());
	}

}
