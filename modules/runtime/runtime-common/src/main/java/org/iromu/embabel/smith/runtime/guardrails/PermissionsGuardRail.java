/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.util.List;

import com.embabel.agent.core.Blackboard;
import com.embabel.common.core.validation.ValidationResult;

/**
 * Checks agent output for permission violations (unauthorized data access or actions).
 *
 * <p>
 * Built reflectively by the platform's registry: no-arg constructor, nothing injectable.
 * Permission rules are supplied via configuration; this rail flags nothing until they are
 * wired. The preventive side-effect seam is {@code ToolCallInspector} (a separate
 * concern).
 */
public final class PermissionsGuardRail extends AbstractReplyGuardRail {

	@Override
	public String getName() {
		return "permissions";
	}

	@Override
	public String getDescription() {
		return "Checks agent output for permission violations (unauthorized data access, actions)";
	}

	@Override
	public ValidationResult validate(String output, Blackboard blackboard) {
		// No permission rules are configured yet, so the rail passes rather than
		// guessing.
		return new ValidationResult(true, List.of());
	}

}
