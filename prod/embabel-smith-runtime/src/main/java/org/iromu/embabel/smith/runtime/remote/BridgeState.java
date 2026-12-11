/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.remote;

import java.util.List;

// An absent sidecar is a value, not an exception — the pane renders "not running" as a state.
public record BridgeState(String name, String baseUrl, String urlProbed, boolean reachable, String reason,
		List<AdvertisedAction> actions) {

	public BridgeState {
		if (reachable && reason != null) {
			throw new IllegalArgumentException(
					"a reachable bridge state carries no failure reason; reason belongs to an unreachable state");
		}
		if (!reachable && !actions.isEmpty()) {
			throw new IllegalArgumentException("an unreachable bridge state carries no advertised actions;"
					+ " actions belong to a reachable state");
		}
	}

	public static BridgeState reachable(RemoteBridge bridge, String urlProbed, List<AdvertisedAction> actions) {
		return new BridgeState(bridge.name(), bridge.baseUrl(), urlProbed, true, null, List.copyOf(actions));
	}

	public static BridgeState unreachable(RemoteBridge bridge, String urlProbed, String reason) {
		return new BridgeState(bridge.name(), bridge.baseUrl(), urlProbed, false, reason, List.of());
	}

}
