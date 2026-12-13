/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.improve;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Pins the {@link LoopSchedulerState} gate. The period is not under test here: it is
 * {@code @Scheduled(fixedDelayString)} wiring in {@code StudioConfiguration}. See
 * docs/architecture/self-improvement-loop.md §Scheduling and idempotency.
 */
@ExtendWith(MockitoExtension.class)
class LoopSchedulerTest {

	@Mock
	LoopService loopService;

	@Test
	void freshStartRunsNoIterations() {
		LoopSchedulerState state = new LoopSchedulerState(false);
		LoopScheduler scheduler = new LoopScheduler(loopService, state);
		scheduler.tick();
		verify(loopService, never()).trigger();
	}

	@Test
	void startRunsIterationsOnEachTick() {
		LoopSchedulerState state = new LoopSchedulerState(false);
		LoopScheduler scheduler = new LoopScheduler(loopService, state);
		state.start();
		scheduler.tick();
		scheduler.tick();
		verify(loopService, times(2)).trigger();
	}

	@Test
	void stopHaltsIterations() {
		LoopSchedulerState state = new LoopSchedulerState(false);
		LoopScheduler scheduler = new LoopScheduler(loopService, state);
		state.start();
		scheduler.tick();
		state.stop();
		scheduler.tick();
		verify(loopService, times(1)).trigger();
	}

	@Test
	void stateReflectsStartStopAndAutoPublish() {
		LoopSchedulerState state = new LoopSchedulerState(false);
		org.assertj.core.api.Assertions.assertThat(state.running()).isFalse();
		state.start();
		org.assertj.core.api.Assertions.assertThat(state.running()).isTrue();
		state.stop();
		org.assertj.core.api.Assertions.assertThat(state.running()).isFalse();
		state.setAutoPublish(true);
		org.assertj.core.api.Assertions.assertThat(state.autoPublish()).isTrue();
	}

}
