/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.probe;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ReachabilityHistoryTest {

	private final ReachabilityHistory history = new ReachabilityHistory();

	@Test
	void aRuntimeRecordsItsFirstObservation() {
		this.history.record("rt-1", true);

		assertThat(this.history.historyFor("rt-1")).singleElement().satisfies((transition) -> {
			assertThat(transition.reachable()).isTrue();
			assertThat(transition.at()).isNotNull();
		});
	}

	@Test
	void aRepeatedVerdictRecordsNothing() {
		this.history.record("rt-1", true);
		this.history.record("rt-1", true);

		assertThat(this.history.historyFor("rt-1")).hasSize(1);
	}

	@Test
	void everyFlipBetweenUpAndDownIsRecorded() {
		this.history.record("rt-1", true);
		this.history.record("rt-1", false);
		this.history.record("rt-1", false);
		this.history.record("rt-1", true);

		assertThat(this.history.historyFor("rt-1")).extracting(ReachabilityTransition::reachable)
			.containsExactly(true, false, true);
	}

	@Test
	void theHistoryKeepsTheLastTwentyTransitions() {
		for (int i = 0; i < 30; i++) {
			this.history.record("rt-1", (i % 2 == 0));
		}

		assertThat(this.history.historyFor("rt-1")).hasSize(20);
	}

	@Test
	void anUnknownRuntimeHasNoHistory() {
		assertThat(this.history.historyFor("nope")).isEmpty();
	}

}
