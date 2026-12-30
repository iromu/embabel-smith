/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.util.List;
import java.util.regex.Pattern;

import com.embabel.agent.core.Blackboard;
import com.embabel.common.core.validation.ValidationError;
import com.embabel.common.core.validation.ValidationResult;
import com.embabel.common.core.validation.ValidationSeverity;

/**
 * Detects secrets (API keys, passwords, tokens) in agent output by regex.
 *
 * <p>
 * Built reflectively by the platform's registry: no-arg constructor, nothing injectable.
 * The patterns below are defaults; deployment-specific patterns belong in configuration.
 */
public final class SecretsGuardRail extends AbstractReplyGuardRail {

	/**
	 * Default secret patterns. These are examples and should be customized per
	 * deployment.
	 */
	private static final List<String> DEFAULT_PATTERNS = List.of("sk-[a-zA-Z0-9]{20,}", "password\\s*[:=]\\s*\\S+",
			"api[_-]?key\\s*[:=]\\s*\\S+");

	private final List<Pattern> patterns;

	/**
	 * Default constructor for reflective instantiation.
	 */
	public SecretsGuardRail() {
		this.patterns = DEFAULT_PATTERNS.stream().map(Pattern::compile).toList();
	}

	@Override
	public String getName() {
		return "secrets";
	}

	@Override
	public String getDescription() {
		return "Detects secrets (API keys, passwords, tokens) in agent output";
	}

	@Override
	public ValidationResult validate(String output, Blackboard blackboard) {
		if (output == null || output.isBlank()) {
			return new ValidationResult(true, List.of());
		}
		for (Pattern pattern : this.patterns) {
			if (pattern.matcher(output).find()) {
				return new ValidationResult(false,
						List.of(new ValidationError("secrets",
								"Agent output contains a potential secret (API key, password, or token)",
								ValidationSeverity.CRITICAL)));
			}
		}
		return new ValidationResult(true, List.of());
	}

}
