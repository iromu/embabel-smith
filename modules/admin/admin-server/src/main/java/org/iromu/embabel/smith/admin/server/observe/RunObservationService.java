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
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.iromu.embabel.smith.admin.client.RunEntry;
import org.iromu.embabel.smith.admin.client.RunStatus;
import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.registry.RuntimeEntry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.stereotype.Service;

/**
 * Follows a viewed run over the runtime's buffered event stream: one subscription per
 * viewed run, opened on observation. A listing-seeded subscription is evicted once its
 * flow is terminal; a subscription the stream filled stays, carrying a path no later seed
 * can rebuild. A stream that dies having taught its flow nothing is dropped, so the next
 * observation rebuilds it; only a flow that learned something stays frozen until the
 * listing carries the verdict, which converges it.
 *
 * @author Ivan Rodriguez
 */
@Service
public class RunObservationService {

	private static final Logger log = LoggerFactory.getLogger(RunObservationService.class);

	private static final String SSE_EVENT_NAME = "agent-process-event";

	private final RegistryService registry;

	private final Map<String, Subscription> subscriptions = new ConcurrentHashMap<>();

	private final JsonMapper json = JsonMapper.builder().build();

	public RunObservationService(RegistryService registry) {
		this.registry = registry;
	}

	public RunFlowView observe(String runtimeIdentity, String runId) {
		RuntimeEntry entry = this.registry.find(runtimeIdentity);
		String key = runtimeIdentity + "/" + runId;
		if (entry == null) {
			return new Subscription(key, null, runId).view();
		}
		Subscription subscription = this.subscriptions.computeIfAbsent(key, (k) -> new Subscription(k, entry, runId));
		subscription.convergeWith(entry);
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

		private volatile boolean connected;

		private Subscription(String key, RuntimeEntry entry, String runId) {
			this.key = key;
			this.runId = runId;
			this.flow = new RunFlow(this.runId);
			seedFrom(entry);
			this.seededTerminal = this.flow.isTerminal();
			if ((entry != null) && (entry.url() != null) && !this.seededTerminal) {
				connect(entry);
			}
		}

		// A run the listing already carries a verdict for — a refusal, above all — is
		// seeded with it, so the flow never shows a refusal as a run in progress.
		private void seedFrom(RuntimeEntry entry) {
			if (entry == null) {
				return;
			}
			for (RunEntry run : entry.pushedRuns()) {
				if (!this.runId.equals(run.runId())) {
					continue;
				}
				FailureSignalClassifier.fromRunEntry(run).ifPresent(this.flow::addSignal);
				if (run.status() == RunStatus.REFUSED) {
					this.flow.markRefused(run.goal(), run.startedAt());
				}
				else if (run.status() != RunStatus.RUNNING) {
					this.flow.markTerminal(statusOf(run.status()), run.goal(), run.startedAt());
				}
			}
		}

		// An action's exception leaves the run without a terminal event the stream would
		// carry, so the listing's verdict — closed there from the runtime's own trace
		// proof — converges the flow here. The reader ends its own stream on the next
		// timeout wake: a disconnect from this thread deadlocks against its blocked read.
		private void convergeWith(RuntimeEntry entry) {
			if (this.flow.isTerminal() || (entry == null)) {
				return;
			}
			for (RunEntry run : entry.pushedRuns()) {
				if (!this.runId.equals(run.runId()) || (run.status() == RunStatus.RUNNING)) {
					continue;
				}
				FailureSignalClassifier.fromRunEntry(run).ifPresent(this.flow::addSignal);
				if (run.status() == RunStatus.REFUSED) {
					this.flow.markRefused(run.goal(), run.startedAt());
				}
				else {
					this.flow.markTerminal(statusOf(run.status()), run.goal(), run.startedAt());
				}
				return;
			}
		}

		private void connect(RuntimeEntry entry) {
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
