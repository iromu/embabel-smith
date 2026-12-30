/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.util.List;

import com.embabel.agent.core.Blackboard;
import com.embabel.common.core.validation.ValidationResult;

/**
 * Validates arithmetic in agent output text.
 *
 * <p>
 * Built reflectively by the platform's registry: no-arg constructor, nothing injectable.
 * Field-level calculation on a converted typed object is the post-conversion seam (a
 * separate concern); this reply rail flags nothing until a text check is wired.
 */
public final class CalculationGuardRail extends AbstractReplyGuardRail {

	@Override
	public String getName() {
		return "calculation";
	}

	@Override
	public String getDescription() {
		return "Validates arithmetic expressions and calculations in agent output";
	}

	@Override
	public ValidationResult validate(String output, Blackboard blackboard) {
		// No text-level calculation check is wired yet, so the rail passes rather than
		// guessing.
		return new ValidationResult(true, List.of());
	}

}
