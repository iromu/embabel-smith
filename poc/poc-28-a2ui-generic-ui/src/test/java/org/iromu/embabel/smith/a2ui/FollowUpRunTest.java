/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.util.Map;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FollowUpRunTest {

	private static final A2uiEmitter EMITTER = new A2uiEmitter();

	@Nested
	class ASuccessfulSubmission {

		@Test
		void theResolvedContextBecomesTheNewRunsInput() {
			var followUp = EMITTER.followUpFrom("submit", Map.of("topic", "quantum computing", "audience", "children"));

			assertThat(followUp).isPresent();
			assertThat(followUp.get().goal()).isEqualTo(A2uiEmitter.FOLLOW_UP_GOAL);
			assertThat(followUp.get().input()).contains("audience: children").contains("topic: quantum computing");
		}

		@Test
		void theInputIsOrderedSoTheSameSubmissionAlwaysReadsTheSame() {
			var first = EMITTER.followUpFrom("submit", Map.of("topic", "t", "audience", "a")).orElseThrow();
			var second = EMITTER.followUpFrom("submit", Map.of("audience", "a", "topic", "t")).orElseThrow();

			assertThat(first.input()).isEqualTo(second.input());
		}

	}

	@Nested
	class AnyOtherAction {

		@Test
		void anUnrelatedActionStartsNothing() {
			assertThat(EMITTER.followUpFrom("cancel", Map.of("topic", "t"))).isEmpty();
		}

		@Test
		void anEmptySubmissionStillNamesAGoalAndCarriesNoInput() {
			var followUp = EMITTER.followUpFrom("submit", Map.of()).orElseThrow();

			assertThat(followUp.goal()).isEqualTo(A2uiEmitter.FOLLOW_UP_GOAL);
			assertThat(followUp.input()).isEmpty();
		}

	}

}
