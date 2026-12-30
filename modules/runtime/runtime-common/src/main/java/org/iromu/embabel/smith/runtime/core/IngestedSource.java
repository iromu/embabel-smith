/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.List;
import java.util.Optional;

import com.embabel.agent.core.Agent;
import org.iromu.embabel.smith.runtime.guardrails.SkillPrescriptions;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;

// Excluded specs are carried rather than dropped: a run that quietly lost one produces a plan nobody can explain.
public record IngestedSource(ResolvedSpecSource source, List<AgentSpec> specs, List<ExcludedSpec> excluded, Agent agent,
		RunReport report, SkillPrescriptions prescriptions) {

	public IngestedSource {
		specs = List.copyOf(specs);
		excluded = List.copyOf(excluded);
		report = (report != null) ? report : RunReport.none();
		prescriptions = (prescriptions != null) ? prescriptions : SkillPrescriptions.empty();
	}

	public IngestedSource(ResolvedSpecSource source, List<AgentSpec> specs, List<ExcludedSpec> excluded, Agent agent) {
		this(source, specs, excluded, agent, RunReport.none(), SkillPrescriptions.empty());
	}

	/** The goal names exported by the ingested specs. */
	public List<String> goalNames() {
		return this.specs.stream().map((spec) -> spec.goal().name()).toList();
	}

	public Optional<ExcludedSpec> excludedSpecForGoal(String goalName) {
		return this.excluded.stream().filter((spec) -> goalName.equals(spec.goalName())).findFirst();
	}

	/** The spec that exports the named goal. */
	public AgentSpec specForGoal(String goalName) {
		return this.specs.stream()
			.filter((spec) -> goalName.equals(spec.goal().name()))
			.findFirst()
			.orElseThrow(() -> new GoalNotFoundException(goalName, goalNames()));
	}

	public record ExcludedSpec(String name, String goalName, List<String> producedTypeNames, String state) {

		public ExcludedSpec {
			producedTypeNames = List.copyOf(producedTypeNames);
		}
	}
}
