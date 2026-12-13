/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.remote;

import java.util.ArrayList;
import java.util.List;

// A malformed entry is reported, never guessed at: inventing a name would contact a host nobody configured.
public final class RemoteBridges {

	private RemoteBridges() {
	}

	// A blank entry is an unset slot, not a malformed one.
	public static Parsed parse(String configured) {
		List<RemoteBridge> bridges = new ArrayList<>();
		List<String> malformed = new ArrayList<>();
		if (configured == null) {
			return new Parsed(List.of(), List.of());
		}
		for (String entry : configured.split(",")) {
			String trimmed = entry.trim();
			if (trimmed.isEmpty()) {
				continue;
			}
			int at = trimmed.indexOf('@');
			String name = (at < 0) ? "" : trimmed.substring(0, at).trim();
			String baseUrl = (at < 0) ? "" : trimmed.substring(at + 1).trim();
			if (name.isEmpty() || baseUrl.isEmpty()) {
				malformed.add(trimmed);
				continue;
			}
			// A trailing slash would put an empty segment in front of the contract path
			// and a running sidecar would read as dead, so the base is normalised here.
			bridges.add(new RemoteBridge(name,
					baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl));
		}
		return new Parsed(List.copyOf(bridges), List.copyOf(malformed));
	}

	public record Parsed(List<RemoteBridge> bridges, List<String> malformed) {
	}

}
