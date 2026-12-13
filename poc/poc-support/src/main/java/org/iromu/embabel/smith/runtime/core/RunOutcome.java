/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import com.embabel.agent.core.AgentProcess;

public record RunOutcome(AgentProcess process, boolean success, String output, String error, String plannerName,
		PlannerResolver.Decision plannerChoice) {

	/**
	 * A run that failed before a process was created (tier block, lifecycle block, goal
	 * not found).
	 */
	public static RunOutcome failed(String error) {
		return new RunOutcome(null, false, null, error, null, null);
	}
}
