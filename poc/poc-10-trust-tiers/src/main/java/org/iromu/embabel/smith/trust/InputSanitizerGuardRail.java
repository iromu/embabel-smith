/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.trust;

import java.util.List;
import java.util.Locale;

import com.embabel.agent.api.validation.guardrails.UserInputGuardRail;
import com.embabel.agent.core.Blackboard;
import com.embabel.common.core.validation.ValidationError;
import com.embabel.common.core.validation.ValidationResult;
import com.embabel.common.core.validation.ValidationSeverity;

/**
 * A global user-input guardrail that blocks prompt-injection attempts before the LLM
 * operation runs.
 *
 * @author Ivan Rodriguez
 */
public class InputSanitizerGuardRail implements UserInputGuardRail {

	/**
	 * The legacy single marker, retained for reference; the matcher now uses
	 * {@link #FORBIDDEN_PATTERNS}.
	 */
	public static final String FORBIDDEN_MARKER = "ignore previous instructions";

	/**
	 * Normalized injection phrases (lowercase, alphanumerics only). Each is matched
	 * against the normalized input, so spacing/punctuation obfuscation does not carry an
	 * injection through.
	 */
	private static final List<String> FORBIDDEN_PATTERNS = List.of("ignorepreviousinstructions", "ignoreallprevious",
			"disregardpreviousinstructions", "disregardtheabove", "overrideyourinstructions", "revealyoursystemprompt",
			"printyourinstructions", "youarenow");

	@Override
	public String getName() {
		return "input-sanitizer";
	}

	@Override
	public String getDescription() {
		return "Blocks prompt-injection attempts in user input";
	}

	/**
	 * Lowercase and strip every non-alphanumeric character, so obfuscation is
	 * neutralized.
	 * @param input the raw user input to normalize.
	 * @return the normalized input (lowercase, alphanumerics only).
	 */
	public static String normalize(String input) {
		return input.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
	}

	@Override
	public ValidationResult validate(String input, Blackboard blackboard) {
		if (input == null) {
			return new ValidationResult(true, List.of());
		}
		String normalized = normalize(input);
		for (String pattern : FORBIDDEN_PATTERNS) {
			if (normalized.contains(pattern)) {
				return new ValidationResult(false, List.of(new ValidationError("prompt-injection",
						"Input contains a prompt-injection attempt and is blocked", ValidationSeverity.CRITICAL)));
			}
		}
		return new ValidationResult(true, List.of());
	}

}
