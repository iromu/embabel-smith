/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.probe;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.iromu.embabel.smith.admin.server.registry.RegistryService;
import org.iromu.embabel.smith.admin.server.registry.RuntimeEntry;
import org.iromu.embabel.smith.admin.server.registry.RuntimeInventory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Probes a registered runtime through its standard served surface — the agent card and
 * the platform introspection — and records the outcome: reachable with its inventory, or
 * unreachable keeping its last successful one.
 *
 * @author Ivan Rodriguez
 */
@Service
public class RuntimeProbeService {

	private static final Logger log = LoggerFactory.getLogger(RuntimeProbeService.class);

	private static final String PLATFORM_INFO = "/api/v1/platform-info";

	private static final String AGENT_CARD = "/a2a/.well-known/agent.json";

	private final RegistryService registry;

	private final ReachabilityHistory history;

	private final RestClient restClient;

	private final JsonMapper json = JsonMapper.builder().build();

	public RuntimeProbeService(RegistryService registry, ReachabilityHistory history,
			RestClient.Builder restClientBuilder) {
		this.registry = registry;
		this.history = history;
		var factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(Duration.ofSeconds(3));
		factory.setReadTimeout(Duration.ofSeconds(5));
		this.restClient = restClientBuilder.requestFactory(factory).build();
	}

	public void probeEntry(RuntimeEntry entry) {
		if (entry.url() == null) {
			return;
		}
		Optional<RuntimeInventory> inventory = probe(entry.url());
		boolean reachable = inventory.isPresent();
		this.registry.recordProbe(entry.identity(), reachable, inventory.orElse(null));
		this.history.record(entry.identity(), reachable);
	}

	public Optional<RuntimeInventory> probe(String baseUrl) {
		String base = baseUrl.replaceAll("/+$", "");
		try {
			JsonNode summary = getJson(base + PLATFORM_INFO);
			// Reachability is the summary alone; the sub-paths and the card enrich the
			// inventory and a miss on any of them leaves that part empty.
			return Optional.of(new RuntimeInventory(summary.path("name").asText(null),
					optionalNames(base + PLATFORM_INFO + "/goals", "name"),
					optionalNames(base + PLATFORM_INFO + "/actions", "name"),
					optionalNames(base + PLATFORM_INFO + "/models", "name"),
					optionalNames(base + PLATFORM_INFO + "/tool-groups", "role", "name"),
					optionalSkillNames(base + AGENT_CARD)));
		}
		catch (RuntimeException ex) {
			log.warn("Probe of {} failed: {}", base, ex.getMessage());
			return Optional.empty();
		}
	}

	private List<String> optionalNames(String url, String... candidateFields) {
		try {
			return names(getJson(url), candidateFields);
		}
		catch (RuntimeException ex) {
			log.debug("Introspection path {} unreadable: {}", url, ex.getMessage());
			return List.of();
		}
	}

	private List<String> optionalSkillNames(String cardUrl) {
		try {
			return names(getJson(cardUrl).path("skills"), "name", "id");
		}
		catch (RuntimeException ex) {
			log.debug("Agent card of {} unreadable: {}", cardUrl, ex.getMessage());
			return List.of();
		}
	}

	private JsonNode getJson(String url) {
		String body = this.restClient.get().uri(url).retrieve().body(String.class);
		return this.json.readTree(body);
	}

	private static List<String> names(JsonNode array, String... candidateFields) {
		List<String> names = new ArrayList<>();
		for (JsonNode element : array) {
			for (String field : candidateFields) {
				if (element.hasNonNull(field)) {
					names.add(element.get(field).asText());
					break;
				}
			}
		}
		return List.copyOf(names);
	}

}
