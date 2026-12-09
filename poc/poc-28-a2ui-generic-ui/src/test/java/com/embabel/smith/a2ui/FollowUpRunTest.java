/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import java.util.Map;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The interactive leg's Java half: what a person's submission asks for once the renderer
 * has resolved it. The frontend test drives a real click and hands the dispatched action
 * here, so the two halves meet on the action's own shape rather than on a shared
 * assumption.
 *
 * <p>
 * A submission starts a new run carrying what was submitted; it does not resume the run
 * that produced the form. That is why the result names a goal and an input instead of a
 * run id.
 */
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
