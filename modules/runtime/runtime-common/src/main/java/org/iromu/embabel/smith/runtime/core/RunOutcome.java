/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import com.embabel.agent.core.AgentProcess;
import com.fasterxml.jackson.databind.JsonNode;

public record RunOutcome(AgentProcess process, boolean success, String output, JsonNode outputJson, String error,
		String plannerName, PlannerResolver.Decision plannerChoice) {

	/** A result whose output is plain text: no structured tree rides with it. */
	public RunOutcome(AgentProcess process, boolean success, String output, String error, String plannerName,
			PlannerResolver.Decision plannerChoice) {
		this(process, success, output, null, error, plannerName, plannerChoice);
	}

	/**
	 * A run that failed before a process was created (tier block, lifecycle block, goal
	 * not found).
	 */
	public static RunOutcome failed(String error) {
		return new RunOutcome(null, false, null, null, error, null, null);
	}
}
