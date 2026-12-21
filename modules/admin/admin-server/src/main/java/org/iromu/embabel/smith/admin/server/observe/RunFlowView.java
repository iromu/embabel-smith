/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.observe;

import java.time.Instant;
import java.util.List;

/**
 * The served shape of one run's observed flow: the plan's steps with their states and
 * their timings as offsets from the run's start, the progress counters, the elapsed time,
 * the failure signals, whether a subscription is following the run live, and the flow
 * gauge's reading — event arrivals in the last minute and the most recent one.
 *
 * @author Ivan Rodriguez
 */
public record RunFlowView(String runId, String goal, String status, List<StepView> steps, int completedSteps,
		int planStepCount, long elapsedMillis, List<RunSignal> signals, boolean live, int eventsLastMinute,
		Instant lastEventAt) {

	public record StepView(String name, String state, Long startMillis, Long endMillis) {
	}

}
