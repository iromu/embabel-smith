/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonInclude(Include.NON_NULL)
/**
 * The scalar model options a step declares under its {@code llm} key — the plain-scalar
 * subset of upstream's {@code LlmOptions}: the model, the model role, the hyperparameter
 * family and the reasoning effort. The composite {@code thinking} object, the
 * {@code Duration} timeout and the criteria-typed model selection have no YAML scalar
 * form and are not carried.
 *
 * @author Ivan Rodriguez
 */
public record LlmSpec(@JsonProperty("model") String model, @JsonProperty("role") String role,
		@JsonProperty("temperature") Double temperature, @JsonProperty("frequencyPenalty") Double frequencyPenalty,
		@JsonProperty("maxTokens") Integer maxTokens, @JsonProperty("presencePenalty") Double presencePenalty,
		@JsonProperty("topK") Integer topK, @JsonProperty("topP") Double topP,
		@JsonProperty("reasoningEffort") String reasoningEffort) {
}
