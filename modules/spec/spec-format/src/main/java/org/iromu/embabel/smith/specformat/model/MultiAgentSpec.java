/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

/**
 * A multi-agent specification: a business process decomposed into {@link AgentSpec}
 * agents, in run order.
 *
 * @author Ivan Rodriguez
 */
@JsonInclude(Include.NON_NULL)
public record MultiAgentSpec(MultiAgentSpecManifest manifest, List<AgentSpec> agents) {

	public MultiAgentSpec {
		agents = (agents != null) ? List.copyOf(agents) : List.of();
	}

	/**
	 * The multi-agent-spec of a named list of agents, recording their run order in the
	 * manifest.
	 * @param process the name of the multi-agent-spec.
	 * @param agents the agents in run order.
	 */
	public MultiAgentSpec(String process, List<AgentSpec> agents) {
		this(new MultiAgentSpecManifest(process, "1.0.0", specNames(agents)), agents);
	}

	/**
	 * A multi-agent specification of one agent — the flat baseline the multi-agent
	 * candidate is compared against.
	 * @param process the name of the multi-agent-spec.
	 * @param agent the single agent.
	 * @return the one-agent multi-agent-spec.
	 */
	public static MultiAgentSpec single(String process, AgentSpec agent) {
		return new MultiAgentSpec(process, List.of(agent));
	}

	/** The multi-agent-spec name, read from the manifest's frozen {@code process} key. */
	public String process() {
		return (this.manifest != null) ? this.manifest.process() : null;
	}

	/** The version of the multi-agent-spec. */
	public String version() {
		return (this.manifest != null) ? this.manifest.version() : null;
	}

	/** The total number of action steps across every agent. */
	public int totalSteps() {
		return this.agents.stream().mapToInt((a) -> a.steps().size()).sum();
	}

	/** The last agent's goal output type — the multi-agent-spec's final deliverable. */
	public String finalOutputType() {
		if (this.agents.isEmpty()) {
			return null;
		}
		AgentSpec last = this.agents.get(this.agents.size() - 1);
		return (last.goal() != null) ? last.goal().outputTypeName() : null;
	}

	/**
	 * The same multi-agent-spec with its agents in a new order, with the manifest's run
	 * order rewritten to match and the manifest's process and version carried over
	 * unchanged. Used by the cycle repair.
	 * @param reordered the agents in their new run order.
	 * @return the reordered multi-agent-spec.
	 */
	public MultiAgentSpec withAgents(List<AgentSpec> reordered) {
		if (this.manifest == null) {
			return new MultiAgentSpec(process(), reordered);
		}
		return new MultiAgentSpec(
				new MultiAgentSpecManifest(this.manifest.process(), this.manifest.version(), specNames(reordered)),
				reordered);
	}

	private static List<AgentSpecEntry> specNames(List<AgentSpec> agents) {
		List<AgentSpecEntry> names = new ArrayList<>();
		if (agents != null) {
			agents.forEach((a) -> names.add(AgentSpecEntry.of(a.name())));
		}
		return names;
	}

}
