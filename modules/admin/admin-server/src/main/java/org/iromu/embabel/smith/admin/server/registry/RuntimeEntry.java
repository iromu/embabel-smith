/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.registry;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.iromu.embabel.smith.admin.client.RunEntry;

/**
 * One registered runtime: its merge identity, how it was registered, whether it is
 * reachable, its last successful inventory, and the runs it pushed with their as-of
 * stamp. A push-only entry carries no URL, so it can never be probed or pulled.
 *
 * @author Ivan Rodriguez
 */
public record RuntimeEntry(String identity, String runtimeId, String url, Set<RegistrationSource> registeredVia,
		Boolean reachable, Instant probedAt, RuntimeInventory inventory, List<RunEntry> pushedRuns, Instant pushedAt) {

	public RuntimeEntry withUrl(String url) {
		return new RuntimeEntry(this.identity, this.runtimeId, url, this.registeredVia, this.reachable, this.probedAt,
				this.inventory, this.pushedRuns, this.pushedAt);
	}

	public RuntimeEntry withRegistration(Set<RegistrationSource> registeredVia) {
		return new RuntimeEntry(this.identity, this.runtimeId, this.url, registeredVia, this.reachable, this.probedAt,
				this.inventory, this.pushedRuns, this.pushedAt);
	}

	public RuntimeEntry withReachable(Boolean reachable, Instant probedAt) {
		return new RuntimeEntry(this.identity, this.runtimeId, this.url, this.registeredVia, reachable, probedAt,
				this.inventory, this.pushedRuns, this.pushedAt);
	}

	// A failed probe keeps the last successful inventory; only a successful one replaces
	// it.
	public RuntimeEntry withProbe(Boolean reachable, Instant probedAt, RuntimeInventory inventory) {
		return new RuntimeEntry(this.identity, this.runtimeId, this.url, this.registeredVia, reachable, probedAt,
				(inventory != null) ? inventory : this.inventory, this.pushedRuns, this.pushedAt);
	}

	public RuntimeEntry withPushedRuns(List<RunEntry> pushedRuns, Instant pushedAt) {
		return new RuntimeEntry(this.identity, this.runtimeId, this.url, this.registeredVia, this.reachable,
				this.probedAt, this.inventory, pushedRuns, pushedAt);
	}

}
