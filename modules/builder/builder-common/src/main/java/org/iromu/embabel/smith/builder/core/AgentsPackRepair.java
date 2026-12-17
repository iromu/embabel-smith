/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentsPack;
import org.iromu.embabel.smith.specformat.validation.AgentsPackValidationResult;
import org.iromu.embabel.smith.specformat.validation.AgentsPackValidator;

public final class AgentsPackRepair {

	/** The number of reorders attempted before a cycle is declared unrepairable. */
	public static final int MAX_ATTEMPTS = 3;

	private AgentsPackRepair() {
	}

	public static Result repair(AgentsPack agentsPack, AgentsPackValidationResult validation) {
		AgentsPack current = agentsPack;
		AgentsPackValidationResult currentValidation = validation;
		int attempts = 0;
		while (currentValidation.hasCycle() && attempts < MAX_ATTEMPTS) {
			List<AgentSpec> ordered = dataOrder(current.agents());
			if (ordered == null || ordered.equals(current.agents())) {
				break;
			}
			attempts++;
			current = current.withAgents(ordered);
			currentValidation = new AgentsPackValidator().validate(current);
		}
		return new Result(current, currentValidation, attempts, attempts > 0 && !currentValidation.hasCycle());
	}

	private static List<AgentSpec> dataOrder(List<AgentSpec> agents) {
		int n = agents.size();
		List<List<Integer>> edges = AgentsPackValidator.dependencyEdges(agents, false);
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

	public record Result(AgentsPack agentsPack, AgentsPackValidationResult validation, int attempts, boolean repaired) {
	}

}
