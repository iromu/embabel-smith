/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.metrics;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;

import org.iromu.embabel.smith.admin.client.RunEntry;
import org.iromu.embabel.smith.admin.client.RunStatus;
import org.iromu.embabel.smith.admin.server.discovery.RunBoard;
import org.iromu.embabel.smith.admin.server.discovery.RunDiscoveryService;
import org.iromu.embabel.smith.admin.server.observe.RunObservationService;
import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.registry.RuntimeEntry;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * The fleet's telemetry over time: every five seconds one sample of the event flow — the
 * summed gauge readings of every run in flight — lands in a ten-minute ring, and the
 * served view stacks the run buckets of the last ten minutes on top of it.
 *
 * @author Ivan Rodriguez
 */
@Service
public class MetricsService {

	// Ten minutes at one sample every five seconds.
	private static final int SAMPLE_CAP = 120;

	private final RegistryService registry;

	private final RunDiscoveryService discovery;

	private final RunObservationService observation;

	private final Deque<MetricsView.MetricSample> samples = new ArrayDeque<>();

	public MetricsService(RegistryService registry, RunDiscoveryService discovery, RunObservationService observation) {
		this.registry = registry;
		this.discovery = discovery;
		this.observation = observation;
	}

	@Scheduled(fixedDelay = 5000, initialDelay = 5000)
	public synchronized void sample() {
		List<RuntimeEntry> runtimes = this.registry.list();
		// The boards pull concurrently: an unreachable runtime's pull stacks its connect
		// timeout, and pulling them one after another would make every sample wait on the
		// slowest dead runtime.
		List<CompletableFuture<RunBoard>> pulls = runtimes.stream()
			.map((entry) -> CompletableFuture.supplyAsync(() -> this.discovery.boardFor(entry)))
			.toList();
		int activeRuns = 0;
		int eventsPerMinute = 0;
		for (int i = 0; i < runtimes.size(); i++) {
			RuntimeEntry entry = runtimes.get(i);
			for (RunEntry run : pulls.get(i).join().runs()) {
				if (run.status() != RunStatus.RUNNING) {
					continue;
				}
				activeRuns++;
				// Observing an in-flight run is what keeps its gauge reading alive; the
				// subscription the observation opens is the same one the canvas would
				// use.
				eventsPerMinute += this.observation.observe(entry.identity(), run.runId()).eventsLastMinute();
			}
		}
		this.samples.addLast(new MetricsView.MetricSample(Instant.now(), eventsPerMinute, activeRuns));
		while (this.samples.size() > SAMPLE_CAP) {
			this.samples.removeFirst();
		}
	}

	public synchronized MetricsView view() {
		List<RuntimeEntry> runtimes = this.registry.list();
		Instant now = Instant.now();
		Instant hourAgo = now.minus(Duration.ofHours(1));
		Instant windowStart = now.minus(Duration.ofMinutes(10));
		int runtimesUp = 0;
		int failedLastHour = 0;
		Map<Instant, int[]> byMinute = new TreeMap<>();
		List<CompletableFuture<RunBoard>> pulls = runtimes.stream()
			.map((entry) -> CompletableFuture.supplyAsync(() -> this.discovery.boardFor(entry)))
			.toList();
		for (int i = 0; i < runtimes.size(); i++) {
			RuntimeEntry entry = runtimes.get(i);
			if (Boolean.TRUE.equals(entry.reachable())) {
				runtimesUp++;
			}
			RunBoard board = pulls.get(i).join();
			for (RunEntry run : board.runs()) {
				Instant started = run.startedAt();
				if ((started == null) || started.isBefore(hourAgo)) {
					continue;
				}
				boolean failed = run.status() == RunStatus.FAILED;
				if (failed) {
					failedLastHour++;
				}
				if (started.isBefore(windowStart)) {
					continue;
				}
				Instant minute = started.truncatedTo(ChronoUnit.MINUTES);
				int[] counts = byMinute.computeIfAbsent(minute, (m) -> new int[3]);
				counts[0]++;
				if (run.status() == RunStatus.COMPLETED) {
					counts[1]++;
				}
				if (failed) {
					counts[2]++;
				}
			}
		}
		List<MetricsView.RunMinute> runs = new ArrayList<>();
		for (Map.Entry<Instant, int[]> bucket : byMinute.entrySet()) {
			int[] counts = bucket.getValue();
			runs.add(new MetricsView.RunMinute(bucket.getKey(), counts[0], counts[1], counts[2]));
		}
		MetricsView.MetricSample latest = this.samples.peekLast();
		int eventsPerMinute = ((latest != null) ? latest.eventsPerMinute() : 0);
		int activeRuns = ((latest != null) ? latest.activeRuns() : 0);
		return new MetricsView(List.copyOf(this.samples), List.copyOf(runs),
				new MetricsView.Tiles(eventsPerMinute, activeRuns, runtimesUp, runtimes.size(), failedLastHour), now);
	}

}
