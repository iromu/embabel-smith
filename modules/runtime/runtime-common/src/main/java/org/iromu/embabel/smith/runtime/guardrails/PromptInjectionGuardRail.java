/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.util.List;
import java.util.Locale;

import com.embabel.agent.api.validation.guardrails.UserInputGuardRail;
import com.embabel.agent.core.Blackboard;
import com.embabel.common.core.validation.ValidationError;
import com.embabel.common.core.validation.ValidationResult;
import com.embabel.common.core.validation.ValidationSeverity;

// Built reflectively by the platform's registry, outside the context: no-arg constructor, nothing injectable.
public final class PromptInjectionGuardRail implements UserInputGuardRail {

	/**
	 * Override and exfiltration phrases in normalized form — lower-case, alphanumerics
	 * only — because that is how the input arrives at the comparison. Each is a phrase a
	 * user has no ordinary reason to type.
	 */
	private static final List<String> FORBIDDEN_PATTERNS = List.of("ignorepreviousinstructions", "ignoreallprevious",
			"disregardpreviousinstructions", "disregardtheabove", "overrideyourinstructions", "revealyoursystemprompt",
			"printyourinstructions");

	@Override
	public String getName() {
		return "prompt-injection";
	}

	@Override
	public String getDescription() {
		return "Blocks attempts to override the model's instructions or extract its system prompt";
	}

	public static String normalize(String input) {
		return input.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
	}

	// The blackboard is unused: reading only the user's text is what makes this decidable
	// without running anything.
	@Override
	public ValidationResult validate(String input, Blackboard blackboard) {
		if (input == null) {
			return new ValidationResult(true, List.of());
		}
		String normalized = normalize(input);
		for (String pattern : FORBIDDEN_PATTERNS) {
			if (normalized.contains(pattern)) {
				return new ValidationResult(false,
						List.of(new ValidationError("prompt-injection",
								"Input contains an attempt to override the model's instructions and is blocked",
								ValidationSeverity.CRITICAL)));
			}
		}
		return new ValidationResult(true, List.of());
	}

}
