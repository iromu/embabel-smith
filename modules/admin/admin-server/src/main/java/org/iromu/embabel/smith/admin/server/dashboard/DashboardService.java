/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.dashboard;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.iromu.embabel.smith.admin.client.RunEntry;
import org.iromu.embabel.smith.admin.client.RunStatus;
import org.iromu.embabel.smith.admin.server.discovery.RunBoard;
import org.iromu.embabel.smith.admin.server.discovery.RunDiscoveryService;
import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.registry.RuntimeEntry;

import org.springframework.stereotype.Service;

/**
 * Assembles the fleet's agent dashboard: every registered runtime's listing — pulled
 * while it answers, pushed otherwise — grouped by the goal each run ran, joined with the
 * goals the runtime's inventory serves so an agent that has never run still reads as
 * served. Agents with runs in flight head the list.
 *
 * @author Ivan Rodriguez
 */
@Service
public class DashboardService {

	private final RegistryService registry;

	private final RunDiscoveryService discovery;

	public DashboardService(RegistryService registry, RunDiscoveryService discovery) {
		this.registry = registry;
		this.discovery = discovery;
	}

	public DashboardView dashboard() {
		List<RuntimeEntry> runtimes = this.registry.list();
		// The boards pull concurrently: an unreachable runtime's pull stacks its connect
		// timeout, and pulling them one after another would make the whole view wait on
		// the
		// slowest dead runtime.
		List<CompletableFuture<RunBoard>> pulls = runtimes.stream()
			.map((entry) -> CompletableFuture.supplyAsync(() -> this.discovery.boardFor(entry)))
			.toList();
		List<AgentView> agents = new ArrayList<>();
		int runtimesUp = 0;
		int activeRuns = 0;
		for (int i = 0; i < runtimes.size(); i++) {
			RuntimeEntry entry = runtimes.get(i);
			if (Boolean.TRUE.equals(entry.reachable())) {
				runtimesUp++;
			}
			RunBoard board = pulls.get(i).join();
			activeRuns += countRunning(board.runs());
			agents.addAll(agentsOf(entry, board.runs()));
		}
		agents.sort(Comparator.comparingInt(AgentView::running)
			.reversed()
			.thenComparing(AgentView::lastRunAt, Comparator.nullsLast(Comparator.reverseOrder()))
			.thenComparing(AgentView::goal));
		return new DashboardView(List.copyOf(agents), runtimesUp, runtimes.size(), activeRuns, Instant.now());
	}

	private static List<AgentView> agentsOf(RuntimeEntry entry, List<RunEntry> runs) {
		Map<String, List<RunEntry>> byGoal = new LinkedHashMap<>();
		for (RunEntry run : runs) {
			if (run.goal() != null) {
				byGoal.computeIfAbsent(run.goal(), (goal) -> new ArrayList<>()).add(run);
			}
		}
		List<String> goals = new ArrayList<>(byGoal.keySet());
		if (entry.inventory() != null) {
			for (String goal : entry.inventory().goals()) {
				if (!byGoal.containsKey(goal)) {
					goals.add(goal);
				}
			}
		}
		List<AgentView> agents = new ArrayList<>();
		for (String goal : goals) {
			agents.add(agentView(entry, goal, byGoal.getOrDefault(goal, List.of())));
		}
		return agents;
	}

	private static AgentView agentView(RuntimeEntry entry, String goal, List<RunEntry> runs) {
		int running = 0;
		int completed = 0;
		int failed = 0;
		RunEntry last = null;
		for (RunEntry run : runs) {
			switch (run.status()) {
				case RUNNING -> running++;
				case COMPLETED -> completed++;
				case FAILED -> failed++;
				default -> {
				}
			}
			if ((last == null) || isNewer(run, last)) {
				last = run;
			}
		}
		return new AgentView(entry.identity(), goal, entry.reachable(), running, completed, failed,
				(last != null) ? last.startedAt() : null, (last != null) ? last.runId() : null);
	}

	private static boolean isNewer(RunEntry candidate, RunEntry current) {
		Instant proposed = candidate.startedAt();
		Instant held = current.startedAt();
		return ((proposed != null) && (held == null || proposed.isAfter(held)));
	}

	private static int countRunning(List<RunEntry> runs) {
		int running = 0;
		for (RunEntry run : runs) {
			if (run.status() == RunStatus.RUNNING) {
				running++;
			}
		}
		return running;
	}

}
