/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.client;

import java.net.URI;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * The runtime's half of the push direction: registers itself with the configured admin
 * server and snapshots its run list to it. With no URL, or no runtime id for the registry
 * to merge by, the bean exists and does nothing.
 *
 * @author Ivan Rodriguez
 */
public class AdminRunPusher {

	private static final Logger log = LoggerFactory.getLogger(AdminRunPusher.class);

	/**
	 * The path the client posts its registration-and-snapshot to, on the server it
	 * registers with.
	 */
	public static final String PUSH_PATH = "/api/admin/runs";

	private final RunListingService listingService;

	private final RestClient restClient;

	private final String runtimeId;

	private final String selfUrl;

	private final Duration pushInterval;

	// Null when pull-only: no scheduler is ever built, so no outbound call can be.
	private final URI pushUri;

	private ScheduledExecutorService scheduler;

	public AdminRunPusher(RunListingService listingService, AdminClientProperties properties, String selfUrl,
			RestClient restClient) {
		this.listingService = listingService;
		this.restClient = restClient;
		this.runtimeId = properties.getRuntimeId();
		this.selfUrl = selfUrl;
		this.pushInterval = properties.getPushInterval();
		String serverUrl = properties.getServerUrl();
		this.pushUri = ((serverUrl != null) && !serverUrl.isBlank())
				? UriComponentsBuilder.fromUriString(serverUrl).path(PUSH_PATH).build().toUri() : null;
	}

	// The first push goes out at once, so a runtime announces itself without waiting
	// for a cadence tick; a failed push retries at the next tick. A runtime that reports
	// no id is never scheduled: the registry refuses its pushes, so each would only warn.
	public void start() {
		if (this.pushUri == null) {
			return;
		}
		if ((this.runtimeId == null) || this.runtimeId.isBlank()) {
			log.warn("Admin client has a server URL but no runtime id; the registry cannot merge "
					+ "a runtime without one, so pushes are disabled");
			return;
		}
		this.scheduler = Executors.newSingleThreadScheduledExecutor((runnable) -> {
			var thread = new Thread(runnable, "admin-client-push");
			thread.setDaemon(true);
			return thread;
		});
		this.scheduler.scheduleWithFixedDelay(this::push, 0, this.pushInterval.toMillis(), TimeUnit.MILLISECONDS);
	}

	void push() {
		var payload = new AdminPushPayload(this.runtimeId, this.selfUrl, this.listingService.listing());
		try {
			this.restClient.post().uri(this.pushUri).body(payload).retrieve().toBodilessEntity();
			log.debug("Pushed {} run entries to {}", payload.runs().size(), this.pushUri);
		}
		catch (RuntimeException ex) {
			log.warn("Admin server push to {} failed: {}", this.pushUri, ex.getMessage());
		}
	}

	public void close() {
		if (this.scheduler != null) {
			this.scheduler.shutdownNow();
		}
	}

}
