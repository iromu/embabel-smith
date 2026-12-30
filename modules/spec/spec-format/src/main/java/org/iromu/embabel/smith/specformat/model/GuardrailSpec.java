/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * An output guardrail declaration — a check on replies, side effects, or typed objects.
 * The serialized form carries the seven declared keys only; the derived predicates below
 * are runtime helpers, kept out of the YAML and JSON with {@link JsonIgnore}.
 *
 * @author Ivan Rodriguez
 */
@JsonInclude(Include.NON_NULL)
public record GuardrailSpec(@JsonProperty("kind") String kind, @JsonProperty("target") String target,
		@JsonProperty("concern") String concern, @JsonProperty("pattern") String pattern,
		@JsonProperty("prompt") String prompt, @JsonProperty("expression") String expression,
		@JsonProperty("severity") String severity) {

	/**
	 * Creates a guardrail with default severity (WARNING).
	 */
	public GuardrailSpec(String kind, String target, String concern, String pattern, String prompt, String expression) {
		this(kind, target, concern, pattern, prompt, expression, "WARNING");
	}

	/**
	 * Validates that the guardrail fields are non-null and valid.
	 * @throws IllegalArgumentException if required fields are null or invalid
	 */
	public GuardrailSpec {
		if (kind == null || kind.isBlank()) {
			throw new IllegalArgumentException("Guardrail kind must not be null or blank");
		}
		if (target == null || target.isBlank()) {
			throw new IllegalArgumentException("Guardrail target must not be null or blank");
		}
		if (concern == null || concern.isBlank()) {
			throw new IllegalArgumentException("Guardrail concern must not be null or blank");
		}
	}

	/**
	 * Returns the severity level, defaulting to WARNING if not set.
	 */
	public String severity() {
		return (this.severity == null || this.severity.isBlank()) ? "WARNING" : this.severity;
	}

	/**
	 * Returns true if this guardrail is deterministic.
	 */
	@JsonIgnore
	public boolean isDeterministic() {
		return "deterministic".equals(this.kind);
	}

	/**
	 * Returns true if this guardrail is model-based.
	 */
	@JsonIgnore
	public boolean isModelBased() {
		return "model-based".equals(this.kind);
	}

	/**
	 * Returns true if this guardrail targets replies.
	 */
	public boolean targetsReply() {
		return "reply".equals(this.target);
	}

	/**
	 * Returns true if this guardrail targets side effects.
	 */
	public boolean targetsSideEffect() {
		return "side-effect".equals(this.target);
	}

	/**
	 * Returns true if this guardrail targets typed objects.
	 */
	public boolean targetsTypedObject() {
		return "typed-object".equals(this.target);
	}

	/**
	 * Returns true if this guardrail should block (CRITICAL severity).
	 */
	@JsonIgnore
	public boolean isBlocking() {
		return "CRITICAL".equals(this.severity);
	}
}
