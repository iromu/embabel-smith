/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.registry;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.iromu.embabel.smith.admin.client.AdminPushPayload;

import org.springframework.stereotype.Service;

/**
 * The registry in memory over the store: entries merge by runtime identity — a
 * self-registration's reported id, or a manual entry's URL when no id is reported — and
 * each entry records every channel it was registered through.
 *
 * @author Ivan Rodriguez
 */
@Service
public class RegistryService {

	private final RegistryStore store;

	private final Map<String, RuntimeEntry> entries = new LinkedHashMap<>();

	public RegistryService(RegistryStore store) {
		this.store = store;
		for (RuntimeEntry entry : store.load()) {
			this.entries.put(entry.identity(), entry);
		}
	}

	public synchronized List<RuntimeEntry> list() {
		return List.copyOf(this.entries.values());
	}

	public synchronized RuntimeEntry find(String identity) {
		return this.entries.get(identity);
	}

	public synchronized RuntimeEntry registerManual(String url, String runtimeId) {
		String normalized = normalizeUrl(url);
		String identity = identity(runtimeId, normalized);
		RuntimeEntry existing = this.entries.get(identity);
		RuntimeEntry entry = ((existing != null) ? existing.withUrl(normalized) : new RuntimeEntry(identity,
				blankToNull(runtimeId), normalized, Set.of(), null, null, null, List.of(), null))
			.withRegistration(withSource(existing, RegistrationSource.MANUAL));
		this.entries.put(identity, entry);
		this.store.save(List.copyOf(this.entries.values()));
		return entry;
	}

	// A push without a runtime id is refused: merging it by its origin would silently
	// collapse unrelated id-less runtimes on one host into a single entry. A URL-keyed
	// manual entry sits outside id-based merging.
	public synchronized RuntimeEntry registerSelf(AdminPushPayload payload) {
		String runtimeId = blankToNull(payload.runtimeId());
		if (runtimeId == null) {
			throw new IllegalArgumentException("A self-registration must report a runtime id");
		}
		RuntimeEntry existing = this.entries.get(runtimeId);
		RuntimeEntry entry = ((existing != null) ? existing
				: new RuntimeEntry(runtimeId, runtimeId, null, Set.of(), null, null, null, List.of(), null))
			.withRegistration(withSource(existing, RegistrationSource.SELF))
			.withPushedRuns(((payload.runs() != null) ? payload.runs() : List.of()), Instant.now());
		// The runtime's own address makes a push-only entry reachable for the pull and
		// the follow; a URL an operator registered by hand stays, being the operator's
		// word on how the runtime is reached.
		String selfUrl = blankToNull(payload.selfUrl());
		if ((selfUrl != null) && (entry.url() == null)) {
			entry = entry.withUrl(selfUrl);
		}
		this.entries.put(runtimeId, entry);
		this.store.save(List.copyOf(this.entries.values()));
		return entry;
	}

	public synchronized void remove(String identity) {
		this.entries.remove(identity);
		this.store.save(List.copyOf(this.entries.values()));
	}

	// A failed probe marks the entry unreachable and keeps its last successful inventory.
	public synchronized void recordProbe(String identity, boolean reachable, RuntimeInventory inventory) {
		RuntimeEntry existing = this.entries.get(identity);
		if (existing == null) {
			return;
		}
		this.entries.put(identity, existing.withProbe(reachable, Instant.now(), inventory));
		this.store.save(List.copyOf(this.entries.values()));
	}

	private static Set<RegistrationSource> withSource(RuntimeEntry existing, RegistrationSource source) {
		Set<RegistrationSource> merged = new LinkedHashSet<>(
				((existing != null) ? existing.registeredVia() : Set.<RegistrationSource>of()));
		merged.add(source);
		return Set.copyOf(merged);
	}

	// The runtime id is the merge identity when a runtime reports one; otherwise the URL
	// the manual registration arrives with — the push channel refuses an id-less payload,
	// so it never reaches the fallback.
	static String identity(String runtimeId, String fallback) {
		return (blankToNull(runtimeId) != null) ? runtimeId.trim() : fallback;
	}

	static String normalizeUrl(String url) {
		String trimmed = url.trim();
		return (trimmed.length() > 1) ? trimmed.replaceAll("/+$", "") : trimmed;
	}

	private static String blankToNull(String value) {
		return ((value != null) && !value.isBlank()) ? value.trim() : null;
	}

}
