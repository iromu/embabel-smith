/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.dashboard;

import java.time.Instant;

/**
 * One agent on the dashboard: the goal a runtime serves, the runtime that serves it,
 * whether that runtime answers, the run counts the agent's listing carries, and the most
 * recent run. An agent the runtime serves but has never run carries zero counts.
 *
 * @author Ivan Rodriguez
 */
public record AgentView(String runtime, String goal, Boolean reachable, int running, int completed, int failed,
		Instant lastRunAt, String lastRunId) {

}
