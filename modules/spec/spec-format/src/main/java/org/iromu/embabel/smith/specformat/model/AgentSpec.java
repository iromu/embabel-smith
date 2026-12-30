/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

@JsonInclude(Include.NON_NULL)
/**
 * An agent spec: the on-disk unit of capability the builder emits and the no-code runtime
 * ingests.
 *
 * @author Ivan Rodriguez
 */

public record AgentSpec(AgentSpecManifest manifest, GoalStepSpec goal, Presentation presentation,
		List<ActionStepSpec> steps, List<FormStepSpec> formSteps, List<DynamicTypeDef> types,
		List<GuardrailSpec> guardrails) {

	public AgentSpec {
		steps = (steps != null) ? List.copyOf(steps) : List.of();
		formSteps = (formSteps != null) ? List.copyOf(formSteps) : List.of();
		types = (types != null) ? List.copyOf(types) : List.of();
		// The manifest carries the agent-level list on disk (the reader copies it in),
		// so a spec built without one answers the manifest's declarations instead of
		// dropping them; the writer then states the spec list into the manifest it
		// writes.
		if ((guardrails == null) && (manifest != null) && (manifest.guardrails() != null)) {
			guardrails = manifest.guardrails();
		}
		guardrails = (guardrails != null) ? List.copyOf(guardrails) : null;
	}

	/** A spec that declares no presentation, which renders through the default. */
	public AgentSpec(AgentSpecManifest manifest, GoalStepSpec goal, Presentation presentation,
			List<ActionStepSpec> steps, List<DynamicTypeDef> types) {
		this(manifest, goal, presentation, steps, List.of(), types, null);
	}

	/** A spec that declares no presentation and no form steps. */
	public AgentSpec(AgentSpecManifest manifest, GoalStepSpec goal, List<ActionStepSpec> steps,
			List<DynamicTypeDef> types) {
		this(manifest, goal, null, steps, List.of(), types, null);
	}

	public String name() {
		return (this.manifest != null) ? this.manifest.name() : null;
	}

	public String version() {
		return (this.manifest != null) ? this.manifest.version() : null;
	}

	/** The output type of the exported goal — the type the runtime returns for a run. */
	public String goalOutputType() {
		return (this.goal != null) ? this.goal.outputTypeName() : null;
	}

	public ActionStepSpec step(String name) {
		return this.steps.stream().filter((s) -> name.equals(s.name())).findFirst().orElse(null);
	}

	public DynamicTypeDef type(String name) {
		return this.types.stream().filter((t) -> name.equals(t.name())).findFirst().orElse(null);
	}
}
