/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.List;
import java.util.Optional;

import com.embabel.agent.core.Agent;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;

// Excluded packs are carried rather than dropped: a run that quietly lost one produces a plan nobody can explain.
public record IngestedSource(ResolvedSpecSource source, List<AgentSpec> packs, List<ExcludedPack> excluded, Agent agent,
		RunReport report) {

	public IngestedSource {
		packs = List.copyOf(packs);
		excluded = List.copyOf(excluded);
		report = (report != null) ? report : RunReport.none();
	}

	public IngestedSource(ResolvedSpecSource source, List<AgentSpec> packs, List<ExcludedPack> excluded, Agent agent) {
		this(source, packs, excluded, agent, RunReport.none());
	}

	/** The goal names exported by the ingested packs. */
	public List<String> goalNames() {
		return this.packs.stream().map((pack) -> pack.goal().name()).toList();
	}

	public Optional<ExcludedPack> excludedPackForGoal(String goalName) {
		return this.excluded.stream().filter((pack) -> goalName.equals(pack.goalName())).findFirst();
	}

	/** The pack that exports the named goal. */
	public AgentSpec packForGoal(String goalName) {
		return this.packs.stream()
			.filter((pack) -> goalName.equals(pack.goal().name()))
			.findFirst()
			.orElseThrow(() -> new GoalNotFoundException(goalName, goalNames()));
	}

	public record ExcludedPack(String name, String goalName, List<String> producedTypeNames, String state) {

		public ExcludedPack {
			producedTypeNames = List.copyOf(producedTypeNames);
		}
	}
}
