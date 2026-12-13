/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonInclude(Include.NON_NULL)
/**
 * A prompt-backed action step — the agent spec's view of an Embabel
 * {@code PromptedActionSpec}.
 *
 * @author Ivan Rodriguez
 */

public record ActionStepSpec(@JsonProperty("stepType") String stepType, @JsonProperty("name") String name,
		@JsonProperty("description") String description, @JsonProperty("inputTypeNames") List<String> inputTypeNames,
		@JsonProperty("outputTypeName") String outputTypeName, @JsonProperty("prompt") String prompt,
		@JsonProperty("pre") List<String> pre, @JsonProperty("post") List<String> post,
		@JsonProperty("cost") Double cost, @JsonProperty("value") Double value,
		@JsonProperty("canRerun") Boolean canRerun, @JsonProperty("nullable") Boolean nullable,
		@JsonProperty("toolGroups") List<String> toolGroups, @JsonProperty("references") List<String> references) {

	/** The step-type discriminator value written to {@code stepType} in the YAML. */
	public static final String STEP_TYPE = "action";

	public ActionStepSpec {
		inputTypeNames = (inputTypeNames != null) ? List.copyOf(inputTypeNames) : List.of();
		pre = (pre != null) ? List.copyOf(pre) : List.of();
		post = (post != null) ? List.copyOf(post) : List.of();
		toolGroups = (toolGroups != null) ? List.copyOf(toolGroups) : List.of();
		references = (references != null) ? List.copyOf(references) : List.of();
	}

	public ActionStepSpec(String stepType, String name, String description, List<String> inputTypeNames,
			String outputTypeName, String prompt, List<String> pre, List<String> post, Double cost, Double value,
			Boolean canRerun, Boolean nullable, List<String> toolGroups) {
		this(stepType, name, description, inputTypeNames, outputTypeName, prompt, pre, post, cost, value, canRerun,
				nullable, toolGroups, List.of());
	}

	public static ActionStepSpec action(String name, String description, List<String> inputTypeNames,
			String outputTypeName, String prompt) {
		return new ActionStepSpec(STEP_TYPE, name, description, inputTypeNames, outputTypeName, prompt, null, null,
				null, null, null, null, null, null);
	}
}
