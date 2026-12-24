/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonInclude(Include.NON_NULL)
/**
 * The exported goal — the agent spec's view of an Embabel {@code GoalSpec}.
 *
 * @author Ivan Rodriguez
 */

public record GoalStepSpec(@JsonProperty("stepType") String stepType, @JsonProperty("name") String name,
		@JsonProperty("description") String description, @JsonProperty("outputTypeName") String outputTypeName,
		@JsonProperty("export") Boolean export, @JsonProperty("remote") Boolean remote,
		@JsonProperty("exportName") String exportName,
		@JsonProperty("startingInputTypeNames") List<String> startingInputTypeNames) {

	/** The step-type discriminator value written to {@code stepType} in the YAML. */
	public static final String STEP_TYPE = "goal";

	public GoalStepSpec {
		// Unlike a declared list elsewhere, this stays null when undeclared: the writer
		// omits it, so a goal without the key round-trips byte-identically.
		startingInputTypeNames = (startingInputTypeNames != null) ? List.copyOf(startingInputTypeNames) : null;
	}

	public GoalStepSpec(String stepType, String name, String description, String outputTypeName, Boolean export) {
		this(stepType, name, description, outputTypeName, export, null, null, null);
	}

	/**
	 * Whether the goal is callable, read from the {@code export} component.
	 * <p>
	 * Ignored by the writer on purpose: without the annotation Jackson serializes this
	 * derived accessor as an extra {@code exported} key beside the real {@code export}
	 * one, and {@code exported} is a key neither this model nor upstream's
	 * {@code GoalSpec} implements — so every pack this repo writes would carry a key the
	 * format's own unknown-key check exists to refuse.
	 * @return true when the goal is exported and therefore callable
	 */
	@JsonIgnore
	public boolean isExported() {
		return Boolean.TRUE.equals(this.export);
	}

	/**
	 * Whether the goal carries any of the format's export declarations — scope, name or
	 * starting inputs. The runtime stages a plain goal under upstream's goal step type
	 * byte-identically and rewrites only a goal carrying one of these, under the smith
	 * goal step type whose emit builds the platform's {@code Export}.
	 * @return true when at least one export declaration is present
	 */
	@JsonIgnore
	public boolean hasExportKeys() {
		return this.remote != null || this.exportName != null || this.startingInputTypeNames != null;
	}

	public static GoalStepSpec exportedGoal(String name, String description, String outputTypeName) {
		return new GoalStepSpec(STEP_TYPE, name, description, outputTypeName, true);
	}
}
