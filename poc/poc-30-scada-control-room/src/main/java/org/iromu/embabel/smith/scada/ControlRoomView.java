/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.scada;

import java.time.Instant;
import java.util.List;

/**
 * The control room's served reading: one snapshot of the fleet's tiles, the merged alarm
 * queue, the reachability strip and the runtime-to-goal agent graph, plus the drilled
 * agent detail — the executing runtime's inventory and its last run's plan — with the
 * feed's own health beside them, so an operator reads "the feed died" rather than a
 * silent empty room.
 *
 * @author Ivan Rodriguez
 */
public record ControlRoomView(Instant asOf, boolean degraded, String degradedReason, Tiles tiles, List<Alarm> alarms,
		List<RuntimeStrip> runtimes, List<Agent> agents) {

	public record Tiles(int eventsPerMinute, int activeRuns, int runtimesUp, int runtimesTotal, int failedLastHour) {
	}

	public record Alarm(String severity, String kind, String detail, String runtime, String runId) {
	}

	public record RuntimeStrip(String identity, Boolean reachable, Instant probedAt, String url) {
	}

	public record Agent(String runtime, String goal, boolean reachable, int running, int completed, int failed,
			String lastRunAt) {
	}

	public record AgentDetail(String runtime, String goal, String url, Boolean reachable, String platform,
			List<String> actions, List<String> models, List<String> toolGroups, List<String> skills, AgentRun lastRun,
			String degradedReason) {
	}

	public record AgentRun(String runId, String status, List<AgentStep> steps) {
	}

	public record AgentStep(String name, String state, Long startMillis, Long endMillis) {
	}

	public record GoalDetail(String goal, List<Provider> providers, String degradedReason) {
	}

	public record Provider(String runtime, String url, Boolean reachable, String platform, int running, int completed,
			int failed, String lastRunAt, AgentRun lastRun) {
	}

}
