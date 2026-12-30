/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.util.List;

import com.embabel.agent.core.Blackboard;
import com.embabel.common.core.validation.ValidationResult;

/**
 * Detects potential hallucinations by comparing agent output against facts on the
 * blackboard.
 *
 * <p>
 * Built reflectively by the platform's registry: no-arg constructor, nothing injectable.
 * Grounding compares the reply against produced facts; this rail flags nothing until that
 * comparison is wired.
 */
public final class HallucinationGuardRail extends AbstractReplyGuardRail {

	@Override
	public String getName() {
		return "hallucination";
	}

	@Override
	public String getDescription() {
		return "Detects potential hallucinations by comparing output against known facts";
	}

	@Override
	public ValidationResult validate(String output, Blackboard blackboard) {
		// Fact-grounding is not wired yet, so the rail passes rather than guessing.
		return new ValidationResult(true, List.of());
	}

}
