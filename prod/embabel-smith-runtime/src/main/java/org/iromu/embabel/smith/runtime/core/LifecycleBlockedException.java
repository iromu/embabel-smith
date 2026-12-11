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

	private final String packName;

	private final String goalName;

	/**
	 * Blocks a goal that only the named retired pack exported.
	 * @param packName the retired pack that alone exported the goal
	 * @param goalName the goal the run asked for
	 */
	public LifecycleBlockedException(String packName, String goalName) {
		super(PREFIX + ": goal '" + goalName + "' is exported only by the retired pack '" + packName
				+ "', which was not deployed. Retirement takes a pack out of the library; the documented revival is an"
				+ " explicit rebuild that republishes it.");
		this.packName = packName;
		this.goalName = goalName;
	}

	/**
	 * The retired pack that alone exported the goal.
	 * @return the pack's name.
	 */
	public String packName() {
		return this.packName;
	}

	/**
	 * The goal the run asked for.
	 * @return the goal name.
	 */
	public String goalName() {
		return this.goalName;
	}

}
