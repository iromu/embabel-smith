/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.improve;

import java.util.concurrent.atomic.AtomicBoolean;

public final class LoopSchedulerState {

	private final AtomicBoolean running;

	private final AtomicBoolean autoPublish;

	public LoopSchedulerState(boolean autoPublish) {
		this.running = new AtomicBoolean(false);
		this.autoPublish = new AtomicBoolean(autoPublish);
	}

	/**
	 * Whether the interval schedule is currently running (default: false).
	 * @return whether the interval schedule is currently running.
	 */
	public boolean running() {
		return this.running.get();
	}

	/** Starts the schedule (idempotent). */
	public void start() {
		this.running.set(true);
	}

	/** Stops the schedule (idempotent). */
	public void stop() {
		this.running.set(false);
	}

	/**
	 * Whether gated candidates are auto-published instead of held for approval.
	 * @return whether gated candidates are auto-published.
	 */
	public boolean autoPublish() {
		return this.autoPublish.get();
	}

	/**
	 * Sets the auto-publish mode.
	 * @param autoPublish the auto-publish mode to set.
	 */
	public void setAutoPublish(boolean autoPublish) {
		this.autoPublish.set(autoPublish);
	}

}
