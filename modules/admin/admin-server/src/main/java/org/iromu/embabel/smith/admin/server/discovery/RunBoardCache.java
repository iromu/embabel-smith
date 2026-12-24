/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.discovery;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.registry.RuntimeEntry;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * The fleet's run boards over one refresh: every registered runtime's board is pulled on
 * a schedule and served to the reads, so a browser poll costs the runtimes nothing and an
 * unreachable runtime's connect timeout stays off the request path. A board the cache has
 * not yet seen — a runtime registered between refreshes — pulls directly until the next
 * refresh covers it.
 *
 * @author Ivan Rodriguez
 */
@Service
public class RunBoardCache {

	private final RegistryService registry;

	private final RunDiscoveryService discovery;

	private final Map<String, RunBoard> boards = new ConcurrentHashMap<>();

	public RunBoardCache(RegistryService registry, RunDiscoveryService discovery) {
		this.registry = registry;
		this.discovery = discovery;
	}

	@Scheduled(fixedDelay = 5000, initialDelay = 1000)
	public synchronized void refresh() {
		List<RuntimeEntry> runtimes = this.registry.list();
		// The pulls run concurrently: an unreachable runtime's pull stacks its connect
		// timeout, and pulling them one after another would make every refresh wait on
		// the slowest dead runtime.
		List<CompletableFuture<RunBoard>> pulls = runtimes.stream()
			.map((entry) -> CompletableFuture.supplyAsync(() -> this.discovery.boardFor(entry)))
			.toList();
		for (int i = 0; i < runtimes.size(); i++) {
			this.boards.put(runtimes.get(i).identity(), pulls.get(i).join());
		}
		this.boards.keySet().removeIf((identity) -> this.registry.find(identity) == null);
	}

	// A cached board serves the read; a miss pulls directly rather than warming the
	// cache, so the listing a convergence read sees stays as fresh as a pull-only
	// surface's — the refresh, not the read, is what keeps the cache warm.
	public RunBoard boardFor(RuntimeEntry entry) {
		RunBoard board = this.boards.get(entry.identity());
		return (board != null) ? board : this.discovery.boardFor(entry);
	}

	// The whole fleet's boards in registry order; a cold cache's pulls run concurrently,
	// so the first fleet-wide read waits on one connect timeout, not on every dead
	// runtime.
	public List<RunBoard> fleetBoards() {
		List<RuntimeEntry> runtimes = this.registry.list();
		List<CompletableFuture<RunBoard>> pulls = runtimes.stream()
			.map((entry) -> CompletableFuture.supplyAsync(() -> this.boardFor(entry)))
			.toList();
		List<RunBoard> boards = new ArrayList<>();
		for (CompletableFuture<RunBoard> pull : pulls) {
			boards.add(pull.join());
		}
		return List.copyOf(boards);
	}

}
