/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.discovery;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.iromu.embabel.smith.admin.client.RunEntry;
import org.iromu.embabel.smith.admin.server.registry.RuntimeEntry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Discovers a registered runtime's runs by pulling its listing endpoint, merged with what
 * the runtime pushed: pulled entries are authoritative per run while the pull succeeds,
 * pushed entries fill the runs the pull did not carry, and a runtime with no URL shows
 * its pushed data with the as-of stamp.
 *
 * @author Ivan Rodriguez
 */
@Service
public class RunDiscoveryService {

	private static final Logger log = LoggerFactory.getLogger(RunDiscoveryService.class);

	private static final String RUNS_PATH = "/api/admin/runs";

	private final RestClient restClient;

	private final JsonMapper json = JsonMapper.builder().build();

	public RunDiscoveryService(RestClient.Builder restClientBuilder) {
		var factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(Duration.ofSeconds(3));
		factory.setReadTimeout(Duration.ofSeconds(5));
		this.restClient = restClientBuilder.requestFactory(factory).build();
	}

	public RunBoard boardFor(RuntimeEntry entry) {
		List<RunEntry> pulled = pull(entry);
		return new RunBoard(entry.identity(), merge(pulled, entry.pushedRuns()), pulled != null, entry.pushedAt());
	}

	// Null when the entry has no URL to pull from or the pull failed: the board then
	// carries the pushed data alone.
	private List<RunEntry> pull(RuntimeEntry entry) {
		if (entry.url() == null) {
			return null;
		}
		try {
			String body = this.restClient.get().uri(entry.url() + RUNS_PATH).retrieve().body(String.class);
			List<RunEntry> runs = new ArrayList<>();
			for (JsonNode node : this.json.readTree(body)) {
				runs.add(this.json.convertValue(node, RunEntry.class));
			}
			return runs;
		}
		catch (RuntimeException ex) {
			log.warn("Pull of {}{} failed: {}", entry.url(), RUNS_PATH, ex.getMessage());
			return null;
		}
	}

	private static List<RunEntry> merge(List<RunEntry> pulled, List<RunEntry> pushed) {
		Map<String, RunEntry> byRunId = new LinkedHashMap<>();
		for (RunEntry run : ((pushed != null) ? pushed : List.<RunEntry>of())) {
			byRunId.put(run.runId(), run);
		}
		if (pulled != null) {
			for (RunEntry run : pulled) {
				byRunId.put(run.runId(), run);
			}
		}
		List<RunEntry> merged = new ArrayList<>(byRunId.values());
		merged.sort(Comparator.comparing(RunEntry::startedAt, Comparator.nullsLast(Comparator.reverseOrder())));
		return List.copyOf(merged);
	}

}
