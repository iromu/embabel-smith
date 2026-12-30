/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.validation.MultiAgentSpecValidationResult;
import org.iromu.embabel.smith.specformat.validation.MultiAgentSpecValidator;

public final class MultiAgentSpecRepair {

	/** The number of reorders attempted before a cycle is declared unrepairable. */
	public static final int MAX_ATTEMPTS = 3;

	private MultiAgentSpecRepair() {
	}

	public static Result repair(MultiAgentSpec multiAgentSpec, MultiAgentSpecValidationResult validation) {
		MultiAgentSpec current = multiAgentSpec;
		MultiAgentSpecValidationResult currentValidation = validation;
		int attempts = 0;
		while (currentValidation.hasCycle() && attempts < MAX_ATTEMPTS) {
			List<AgentSpec> ordered = dataOrder(current.agents());
			if (ordered == null || ordered.equals(current.agents())) {
				break;
			}
			attempts++;
			current = current.withAgents(ordered);
			currentValidation = new MultiAgentSpecValidator().validate(current);
		}
		return new Result(current, currentValidation, attempts, attempts > 0 && !currentValidation.hasCycle());
	}

	private static List<AgentSpec> dataOrder(List<AgentSpec> agents) {
		int n = agents.size();
		List<List<Integer>> edges = MultiAgentSpecValidator.dependencyEdges(agents, false);
		int[] incoming = new int[n];
		for (List<Integer> outgoing : edges) {
			for (int to : outgoing) {
				incoming[to]++;
			}
		}
		PriorityQueue<Integer> ready = new PriorityQueue<>();
		for (int i = 0; i < n; i++) {
			if (incoming[i] == 0) {
				ready.add(i);
			}
		}
		List<AgentSpec> ordered = new ArrayList<>();
		while (!ready.isEmpty()) {
			int node = ready.poll();
			ordered.add(agents.get(node));
			for (int to : edges.get(node)) {
				if (--incoming[to] == 0) {
					ready.add(to);
				}
			}
		}
		// Agents left over are the ones no order can place after their own producers.
		return (ordered.size() == n) ? ordered : null;
	}

	public record Result(MultiAgentSpec multiAgentSpec, MultiAgentSpecValidationResult validation, int attempts,
			boolean repaired) {
	}

}
