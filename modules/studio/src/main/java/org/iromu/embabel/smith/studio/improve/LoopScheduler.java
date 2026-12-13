/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.improve;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class LoopScheduler {

	private static final Logger log = LoggerFactory.getLogger(LoopScheduler.class);

	private final LoopService loopService;

	private final LoopSchedulerState state;

	public LoopScheduler(LoopService loopService, LoopSchedulerState state) {
		this.loopService = loopService;
		this.state = state;
	}

	@Scheduled(fixedDelayString = "${embabel-smith.studio.loop.interval:60000}")
	public void tick() {
		if (!this.state.running()) {
			return; // the schedule is off; the loop runs only when started or triggered
					// on demand
		}
		log.debug("scheduled loop iteration");
		this.loopService.trigger();
	}

}
