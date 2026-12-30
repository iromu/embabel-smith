/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

// Not a GoalNotFoundException: the improvement loop would read a policy outcome as a spec defect.
public class LifecycleBlockedException extends RuntimeException {

	/**
	 * The stable prefix of the message — the string the studio matches, as it matches the
	 * trust-tier prefix.
	 */
	public static final String PREFIX = "Run blocked by lifecycle state";

	private final String specName;

	private final String goalName;

	/**
	 * Blocks a goal that only the named retired spec exported.
	 * @param specName the retired spec that alone exported the goal
	 * @param goalName the goal the run asked for
	 */
	public LifecycleBlockedException(String specName, String goalName) {
		super(PREFIX + ": goal '" + goalName + "' is exported only by the retired agent specification '" + specName
				+ "', which was not deployed. Retirement takes an agent specification out of the library; the"
				+ " documented revival is an explicit rebuild that republishes it.");
		this.specName = specName;
		this.goalName = goalName;
	}

	/**
	 * The retired spec that alone exported the goal.
	 * @return the spec's name.
	 */
	public String specName() {
		return this.specName;
	}

	/**
	 * The goal the run asked for.
	 * @return the goal name.
	 */
	public String goalName() {
		return this.goalName;
	}

}
