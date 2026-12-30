/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.validation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;

/**
 * The cross-agent soundness check for an {@link MultiAgentSpec} — how the agents hand off
 * to each other.
 *
 * @author Ivan Rodriguez
 */
public class MultiAgentSpecValidator {

	private static final String USER_INPUT = "UserInput";

	// Validates the cross-agent hand-offs of a multi-agent specification.
	public MultiAgentSpecValidationResult validate(MultiAgentSpec multiAgentSpec) {
		List<AgentSpec> agents = multiAgentSpec.agents();
		if (agents.isEmpty()) {
			return new MultiAgentSpecValidationResult(List.of("The multi-agent-spec has no agents."), 0, false,
					List.of());
		}

		List<String> issues = new ArrayList<>(goalNameCollisions(agents));
		Flow flow = checkFlow(agents);
		issues.addAll(flow.issues);
		issues.addAll(unfedInputs(agents));

		List<String> cycle = findCycle(agents);
		if (!cycle.isEmpty()) {
			issues.add("Circular dependency between agents: " + String.join(" -> ", cycle) + " -> " + cycle.get(0));
		}
		return new MultiAgentSpecValidationResult(issues, sharedTypeCount(agents), flow.connected, cycle);
	}

	// The per-agent checks and the forward reachability of the final goal, walked in run
	// order from UserInput.
	private static Flow checkFlow(List<AgentSpec> agents) {
		List<String> issues = new ArrayList<>();
		Set<String> available = new HashSet<>();
		available.add(USER_INPUT);
		boolean connected = false;

		for (int i = 0; i < agents.size(); i++) {
			AgentSpec agent = agents.get(i);
			String label = "agent '" + agent.name() + "'";
			if (agent.goal() == null || !agent.goal().isExported()) {
				issues.add(label + " has no exported goal.");
			}
			if (agent.steps().isEmpty()) {
				issues.add(label + " has no action steps.");
				continue;
			}
			// The missing goal already stands as the issue above, so the goal-output
			// checks inspect one only when there is one.
			String goalOutput = (agent.goal() != null) ? shortName(agent.goal().outputTypeName()) : null;
			if (agent.goal() != null && (goalOutput == null
					|| agent.steps().stream().noneMatch((s) -> goalOutput.equals(shortName(s.outputTypeName()))))) {
				issues.add(label + " goal output '" + agent.goal().outputTypeName()
						+ "' is not produced by any of its own steps.");
			}

			boolean entered = (i == 0) || consumesAvailable(agent, available);
			if (!entered) {
				issues.add(label + " is not connected to the multi-agent-spec (no earlier agent feeds it).");
			}

			Set<String> local = new HashSet<>(available);
			boolean changed = true;
			while (changed) {
				changed = false;
				for (ActionStepSpec step : agent.steps()) {
					String output = shortName(step.outputTypeName());
					if (output != null && !local.contains(output) && inputsSatisfied(step, local)) {
						local.add(output);
						changed = true;
					}
				}
			}
			if (goalOutput != null && local.contains(goalOutput)) {
				available.add(goalOutput);
				connected = (i == agents.size() - 1);
			}
			else if (goalOutput != null && entered) {
				issues.add(label + " goal output '" + agent.goal().outputTypeName()
						+ "' is not reachable from the multi-agent-spec entry.");
			}
		}
		return new Flow(issues, connected);
	}

	// Two or more agents exporting the same goal name — the runtime rejects this.
	private static List<String> goalNameCollisions(List<AgentSpec> agents) {
		Map<String, List<String>> goalToAgents = new HashMap<>();
		for (AgentSpec agent : agents) {
			if (agent.goal() != null && agent.goal().name() != null) {
				goalToAgents.computeIfAbsent(agent.goal().name(), (k) -> new ArrayList<>()).add(agent.name());
			}
		}
		List<String> issues = new ArrayList<>();
		for (Map.Entry<String, List<String>> entry : goalToAgents.entrySet()) {
			if (entry.getValue().size() > 1) {
				issues
					.add("Goal name '" + entry.getKey() + "' is exported by more than one agent: " + entry.getValue());
			}
		}
		return issues;
	}

	// Step inputs no agent in the spec produces — a hand-off the model named but never
	// wired.
	private static List<String> unfedInputs(List<AgentSpec> agents) {
		Set<String> produced = new HashSet<>();
		produced.add(USER_INPUT);
		for (AgentSpec agent : agents) {
			for (ActionStepSpec step : agent.steps()) {
				addNonNull(produced, shortName(step.outputTypeName()));
			}
			if (agent.goal() != null) {
				addNonNull(produced, shortName(agent.goal().outputTypeName()));
			}
		}
		List<String> issues = new ArrayList<>();
		for (AgentSpec agent : agents) {
			for (ActionStepSpec step : agent.steps()) {
				for (String input : step.inputTypeNames()) {
					if (!produced.contains(shortName(input))) {
						issues.add("agent '" + agent.name() + "' step '" + step.name() + "' needs input '" + input
								+ "', which no agent produces.");
					}
				}
			}
		}
		return issues;
	}

	// The number of distinct types referenced by more than one agent — the cross-agent
	// glue that distinguishes a decomposed multi-agent-spec from a set of unrelated
	// specs.
	private static int sharedTypeCount(List<AgentSpec> agents) {
		Map<String, Set<String>> typeToAgents = new HashMap<>();
		for (AgentSpec agent : agents) {
			for (String type : referencedTypes(agent)) {
				typeToAgents.computeIfAbsent(type, (k) -> new HashSet<>()).add(agent.name());
			}
		}
		int shared = 0;
		for (Set<String> owners : typeToAgents.values()) {
			if (owners.size() > 1) {
				shared++;
			}
		}
		return shared;
	}

	// The circular dependency in the multi-agent-spec, if any. A cycle means the declared
	// order and the data flow contradict each other — an agent is asked to run before the
	// agent whose output it feeds — or that two agents genuinely depend on each other's
	// outputs.
	private static List<String> findCycle(List<AgentSpec> agents) {
		List<List<Integer>> edges = dependencyEdges(agents, true);
		return firstCycle(agents, edges);
	}

	// The agent-level dependency graph: which agent must run before which. Without
	// sequence edges the graph is the pure data flow, which is what a repair reorders
	// against.
	public static List<List<Integer>> dependencyEdges(List<AgentSpec> agents, boolean withSequence) {
		int n = agents.size();
		List<List<Integer>> edges = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			edges.add(new ArrayList<>());
		}
		if (withSequence) {
			for (int i = 0; i + 1 < n; i++) {
				edges.get(i).add(i + 1);
			}
		}
		Map<String, Integer> producerOf = new LinkedHashMap<>();
		for (int i = 0; i < n; i++) {
			for (String type : producedTypes(agents.get(i))) {
				producerOf.putIfAbsent(type, i);
			}
		}
		for (int consumer = 0; consumer < n; consumer++) {
			for (String type : consumedTypes(agents.get(consumer))) {
				Integer producer = producerOf.get(type);
				if (producer != null && producer != consumer && !edges.get(producer).contains(consumer)) {
					edges.get(producer).add(consumer);
				}
			}
		}
		return edges;
	}

	// The first cycle reachable in an adjacency list, found by a depth-first walk.
	static List<String> firstCycle(List<AgentSpec> agents, List<List<Integer>> edges) {
		int[] state = new int[agents.size()];
		List<Integer> path = new ArrayList<>();
		for (int start = 0; start < agents.size(); start++) {
			List<String> cycle = walk(agents, edges, state, path, start);
			if (!cycle.isEmpty()) {
				return cycle;
			}
		}
		return List.of();
	}

	private static List<String> walk(List<AgentSpec> agents, List<List<Integer>> edges, int[] state, List<Integer> path,
			int node) {
		if (state[node] == 2) {
			return List.of();
		}
		if (state[node] == 1) {
			List<String> cycle = new ArrayList<>();
			for (int i = path.indexOf(node); i < path.size(); i++) {
				cycle.add(agents.get(path.get(i)).name());
			}
			return cycle;
		}
		state[node] = 1;
		path.add(node);
		for (int next : edges.get(node)) {
			List<String> cycle = walk(agents, edges, state, path, next);
			if (!cycle.isEmpty()) {
				return cycle;
			}
		}
		path.remove(path.size() - 1);
		state[node] = 2;
		return List.of();
	}

	/**
	 * The types an agent makes available to the agents after it.
	 * @param agent the agent to inspect
	 * @return the types its steps and its goal produce
	 */
	static Set<String> producedTypes(AgentSpec agent) {
		Set<String> produced = new LinkedHashSet<>();
		for (ActionStepSpec step : agent.steps()) {
			addNonNull(produced, shortName(step.outputTypeName()));
		}
		if (agent.goal() != null) {
			addNonNull(produced, shortName(agent.goal().outputTypeName()));
		}
		return produced;
	}

	/**
	 * The types an agent asks the agents before it for.
	 * @param agent the agent to inspect
	 * @return the types its steps consume, {@code UserInput} excluded
	 */
	static Set<String> consumedTypes(AgentSpec agent) {
		Set<String> consumed = new LinkedHashSet<>();
		for (ActionStepSpec step : agent.steps()) {
			for (String input : step.inputTypeNames()) {
				addNonNull(consumed, shortName(input));
			}
		}
		consumed.remove(USER_INPUT);
		return consumed;
	}

	private static Set<String> referencedTypes(AgentSpec agent) {
		Set<String> referenced = new LinkedHashSet<>(consumedTypes(agent));
		referenced.addAll(producedTypes(agent));
		return referenced;
	}

	private static boolean consumesAvailable(AgentSpec agent, Set<String> available) {
		for (ActionStepSpec step : agent.steps()) {
			for (String input : step.inputTypeNames()) {
				if (available.contains(shortName(input))) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean inputsSatisfied(ActionStepSpec step, Set<String> available) {
		// A step declaring no inputs requires nothing, so allMatch over the empty list is
		// vacuously true — such steps seed the flow rather than blocking it.
		return step.inputTypeNames().stream().allMatch((input) -> available.contains(shortName(input)));
	}

	private static void addNonNull(Set<String> set, String value) {
		if (value != null) {
			set.add(value);
		}
	}

	// The short name of a declared type: a step may name a type by its fully-qualified
	// name, and both spellings are the same hand-off.
	static String shortName(String typeName) {
		if (typeName == null || typeName.isBlank()) {
			return null;
		}
		int idx = typeName.lastIndexOf('.');
		return (idx >= 0) ? typeName.substring(idx + 1) : typeName;
	}

	private record Flow(List<String> issues, boolean connected) {
	}

}
