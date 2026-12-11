/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.remote;

import java.util.List;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BridgeStateTest {

	private static final AdvertisedAction DIGEST = new AdvertisedAction("remoteDigest", "digest the text",
			List.of(AdvertisedAction.USER_INPUT));

	@Nested
	class AReachableState {

		@Test
		void throwsWhenItCarriesAFailureReason() {
			assertThatThrownBy(() -> new BridgeState("digest", "http://127.0.0.1:18090",
					"http://127.0.0.1:18090/api/v1/actions", true, "answered HTTP 503", List.of()))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("reachable bridge state carries no failure reason");
		}

	}

	@Nested
	class AnUnreachableState {

		@Test
		void throwsWhenItCarriesAdvertisedActions() {
			assertThatThrownBy(() -> new BridgeState("digest", "http://127.0.0.1:18090",
					"http://127.0.0.1:18090/api/v1/actions", false, "answered HTTP 503", List.of(DIGEST)))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("unreachable bridge state carries no advertised actions");
		}

	}

}
