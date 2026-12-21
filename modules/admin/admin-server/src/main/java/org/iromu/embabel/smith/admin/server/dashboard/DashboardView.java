/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.dashboard;

import java.time.Instant;
import java.util.List;

/**
 * The fleet's agent dashboard: every agent of every registered runtime with its live run
 * counts, and the fleet totals heading it — runtimes up, runs in flight, and the moment
 * the dashboard was assembled.
 *
 * @author Ivan Rodriguez
 */
public record DashboardView(List<AgentView> agents, int runtimesUp, int runtimesTotal, int activeRuns, Instant asOf) {

}
