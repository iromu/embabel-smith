/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.observe;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.iromu.embabel.smith.admin.client.RunEntry;
import org.iromu.embabel.smith.admin.client.RunStatus;
import org.iromu.embabel.smith.admin.server.discovery.RunBoard;
import org.iromu.embabel.smith.admin.server.discovery.RunDiscoveryService;
import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.registry.RuntimeEntry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Follows a viewed run over the runtime's buffered event stream: one subscription per
 * viewed run, opened on observation. The seeding and the convergence read the merged
 * board listing, so a runtime that only serves its listing flows too. A listing-seeded
 * subscription is evicted once its flow is terminal; a stream that dies having taught its
 * flow nothing is dropped for the next observation to rebuild.
 *
 * @author Ivan Rodriguez
 */
@Service
public class RunObservationService {

	private static final Logger log = LoggerFactory.getLogger(RunObservationService.class);

	private static final String SSE_EVENT_NAME = "agent-process-event";

	private static final String RUNS_PATH = "/api/admin/runs";

	private final RegistryService registry;

	private final RunDiscoveryService discovery;

	private final Map<String, Subscription> subscriptions = new ConcurrentHashMap<>();

	private final RestClient restClient;

	private final JsonMapper json = JsonMapper.builder().build();

	public RunObservationService(RegistryService registry, RunDiscoveryService discovery,
			RestClient.Builder restClientBuilder) {
		this.registry = registry;
		this.discovery = discovery;
		var factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(Duration.ofSeconds(3));
		factory.setReadTimeout(Duration.ofSeconds(5));
		this.restClient = restClientBuilder.requestFactory(factory).build();
	}

	public RunFlowView observe(String runtimeIdentity, String runId) {
		RuntimeEntry entry = this.registry.find(runtimeIdentity);
		String key = runtimeIdentity + "/" + runId;
		if (entry == null) {
			return new Subscription(key, null, null, runId).view();
		}
		// The observation seeds and converges from the merged board listing — pulled
		// while the runtime answers, pushed otherwise — the same listing the board
		// surface serves, so a manually registered runtime whose runs are never pushed
		// still flows.
		RunBoard board = this.discovery.boardFor(entry);
		Subscription subscription = this.subscriptions.computeIfAbsent(key,
				(k) -> new Subscription(k, board, entry, runId));
		subscription.convergeWith(board);
		subscription.seedRecordedSteps(entry);
		// A listing-seeded subscription adds nothing by staying: the next observation
		// re-seeds the same verdict. One the stream filled or the listing converged
		// mid-observation carries state no later seed can rebuild, so it stays.
		if (subscription.seededTerminal) {
			this.subscriptions.remove(key, subscription);
		}
		return subscription.view();
	}

	private final class Subscription {

		private final String key;

		private final String runId;

		private final RunFlow flow;

		// True when the listing already carried the run's verdict at construction: the
		// stream was never opened, and a later observation re-seeds the same verdict.
		private final boolean seededTerminal;

		// A refusal never became a process, so its trace record carries no steps: the
		// recorded-steps fetch is skipped for it.
		private boolean refusal;

		private volatile boolean connected;

		private Subscription(String key, RunBoard board, RuntimeEntry entry, String runId) {
			this.key = key;
			this.runId = runId;
			this.flow = new RunFlow(this.runId);
			seedFrom(board);
			this.seededTerminal = this.flow.isTerminal();
			if (!this.seededTerminal) {
				connect(entry);
			}
		}

		// A run the listing already carries a verdict for — a refusal, above all — is
		// seeded with it, so the flow never shows a refusal as a run in progress.
		private void seedFrom(RunBoard board) {
			if (board == null) {
				return;
			}
			for (RunEntry run : board.runs()) {
				if (!this.runId.equals(run.runId())) {
					continue;
				}
				FailureSignalClassifier.fromRunEntry(run).ifPresent(this.flow::addSignal);
				if (run.status() == RunStatus.REFUSED) {
					this.flow.markRefused(run.goal(), run.startedAt());
					this.refusal = true;
				}
				else if (run.status() == RunStatus.RUNNING) {
					this.flow.markRunning(run.goal(), run.startedAt());
				}
				else {
					this.flow.markTerminal(statusOf(run.status()), run.goal(), run.startedAt());
				}
			}
		}

		// A flow seeded with a terminal verdict and taught nothing by the stream takes
		// the run's steps from the runtime's trace store, so a finished run's canvas
		// carries its recorded path instead of an empty stage. The trace carries no start
		// time, so the steps read sequentially and their durations stack into offsets.
		private void seedRecordedSteps(RuntimeEntry entry) {
			if (this.flow.isTerminal() && !this.flow.hasSteps() && !this.refusal && (entry != null)
					&& (entry.url() != null)) {
				try {
					String body = RunObservationService.this.restClient.get()
						.uri(entry.url() + RUNS_PATH + "/" + this.runId + "/steps")
						.retrieve()
						.body(String.class);
					List<RunFlow.StepSeed> seeds = new ArrayList<>();
					long cursor = 0;
					for (JsonNode step : RunObservationService.this.json.readTree(body)) {
						long duration = step.path("durationMs").asLong(0);
						Long start = null;
						Long end = null;
						if (duration > 0) {
							start = cursor;
							end = cursor + duration;
							cursor = end;
						}
						seeds.add(new RunFlow.StepSeed(step.path("name").asText("step"),
								step.path("status").asText("failed"), start, end));
					}
					this.flow.seedSteps(seeds);
				}
				catch (RuntimeException ex) {
					log.debug("Recorded steps of {} unreadable: {}", this.runId, ex.getMessage());
				}
			}
		}

		// An action's exception leaves the run without a terminal event the stream would
		// carry, so the listing's verdict — closed there from the runtime's own trace
		// proof — converges the flow here. The reader ends its own stream on the next
		// timeout wake: a disconnect from this thread deadlocks against its blocked read.
		private void convergeWith(RunBoard board) {
			if (this.flow.isTerminal() || (board == null)) {
				return;
			}
			for (RunEntry run : board.runs()) {
				if (!this.runId.equals(run.runId()) || (run.status() == RunStatus.RUNNING)) {
					continue;
				}
				FailureSignalClassifier.fromRunEntry(run).ifPresent(this.flow::addSignal);
				if (run.status() == RunStatus.REFUSED) {
					this.flow.markRefused(run.goal(), run.startedAt());
					this.refusal = true;
				}
				else {
					this.flow.markTerminal(statusOf(run.status()), run.goal(), run.startedAt());
				}
				return;
			}
		}

		private void connect(RuntimeEntry entry) {
			if ((entry == null) || (entry.url() == null)) {
				return;
			}
			this.connected = true;
			Thread thread = new Thread(() -> consume(entry.url() + "/events/process/" + this.runId),
					"admin-sse-" + this.runId);
			thread.setDaemon(true);
			thread.start();
		}

		private void consume(String url) {
			try {
				HttpURLConnection stream = (HttpURLConnection) URI.create(url).toURL().openConnection();
				stream.setRequestProperty("Accept", "text/event-stream");
				stream.setConnectTimeout(3000);
				// The timeout wake lets the reader end a run the stream never carries a
				// terminal event for; the listing's convergence makes it terminal.
				stream.setReadTimeout(5000);
				try (BufferedReader reader = new BufferedReader(
						new InputStreamReader(stream.getInputStream(), StandardCharsets.UTF_8))) {
					String eventName = null;
					StringBuilder data = new StringBuilder();
					while (!this.flow.isTerminal()) {
						String line;
						try {
							line = reader.readLine();
						}
						catch (SocketTimeoutException ex) {
							continue;
						}
						if (line == null) {
							break;
						}
						if (line.startsWith("event:")) {
							eventName = line.substring(6).trim();
						}
						else if (line.startsWith("data:")) {
							if (!data.isEmpty()) {
								data.append('\n');
							}
							data.append(line.substring(5).trim());
						}
						else if (line.isEmpty()) {
							if (!data.isEmpty() && SSE_EVENT_NAME.equals(eventName)) {
								this.flow.applyEvent(RunObservationService.this.json.readTree(data.toString()));
							}
							eventName = null;
							data.setLength(0);
						}
					}
				}
			}
			catch (Exception ex) {
				log.debug("Event stream of {} ended: {}", url, ex.getMessage());
			}
			finally {
				this.connected = false;
				// A dead stream that taught the flow nothing is rebuilt by the next
				// observation; a flow that learned something stays, carrying its path.
				if (!this.flow.isTerminal() && this.flow.isEmpty()) {
					RunObservationService.this.subscriptions.remove(this.key, this);
				}
			}
		}

		// A flow that reached a terminal state is no longer live, whether the stream
		// carried the verdict or the listing's did.
		private RunFlowView view() {
			return this.flow.snapshot(this.connected && !this.flow.isTerminal());
		}

		private static String statusOf(RunStatus status) {
			return switch (status) {
				case COMPLETED -> "completed";
				case FAILED -> "failed";
				case TERMINATED -> "terminated";
				case REFUSED -> "refused";
				case RUNNING -> "running";
			};
		}

	}

}
