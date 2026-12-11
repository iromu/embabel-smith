/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.trace;

import org.iromu.embabel.smith.common.trace.TraceStore;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class TraceRecorderTest {

	private final TraceStore store = mock(TraceStore.class);

	@Nested
	class WithANonPositiveExcerptLimit {

		@Test
		void throwsWhenTheLimitIsZero() {
			assertThatThrownBy(() -> new TraceRecorder(store, 0)).isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("trace excerpt limit must be positive");
		}

		@Test
		void throwsWhenTheLimitIsNegative() {
			assertThatThrownBy(() -> new TraceRecorder(store, -1)).isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("trace excerpt limit must be positive");
		}

	}

}
