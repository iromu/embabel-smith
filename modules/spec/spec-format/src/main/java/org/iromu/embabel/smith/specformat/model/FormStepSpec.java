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
 * An approval-gate step — the agent spec's view of a form step that parks the run onto
 * the upstream hitl layer. The form renders one control per property of the declared
 * output type, and the step carries the instruction shown beside it. The step is not
 * prompt-backed, so the format's prompt invariant does not apply to it.
 *
 * @author Ivan Rodriguez
 */
public record FormStepSpec(@JsonProperty("stepType") String stepType, @JsonProperty("name") String name,
		@JsonProperty("description") String description, @JsonProperty("instruction") String instruction,
		@JsonProperty("outputTypeName") String outputTypeName) {

	/** The step-type discriminator value written to {@code stepType} in the YAML. */
	public static final String STEP_TYPE = "form";

	public static FormStepSpec form(String name, String description, String instruction, String outputTypeName) {
		return new FormStepSpec(STEP_TYPE, name, description, instruction, outputTypeName);
	}
}
