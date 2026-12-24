/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.probe;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

/**
 * The reachability history per registered runtime: every up/down flip a probe recorded,
 * oldest first, so a flapping runtime is visible rather than only its current verdict.
 * The history lives in memory — it is the probe's own reading, not operator state.
 *
 * @author Ivan Rodriguez
 */
@Service
public class ReachabilityHistory {

	private static final int CAP = 20;

	private final Map<String, Deque<ReachabilityTransition>> transitions = new LinkedHashMap<>();

	public synchronized void record(String identity, boolean reachable) {
		Deque<ReachabilityTransition> history = this.transitions.computeIfAbsent(identity, (key) -> new ArrayDeque<>());
		ReachabilityTransition last = history.peekLast();
		if ((last != null) && (last.reachable() == reachable)) {
			return;
		}
		history.addLast(new ReachabilityTransition(Instant.now(), reachable));
		while (history.size() > CAP) {
			history.removeFirst();
		}
	}

	public synchronized List<ReachabilityTransition> historyFor(String identity) {
		Deque<ReachabilityTransition> history = this.transitions.get(identity);
		return ((history != null) ? List.copyOf(history) : List.of());
	}

}
