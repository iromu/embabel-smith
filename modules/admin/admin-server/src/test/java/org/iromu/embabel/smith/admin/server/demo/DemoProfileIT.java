/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.demo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.iromu.embabel.smith.admin.server.EmbabelSmithAdminApplication;
import org.junit.jupiter.api.Test;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The demo profile end to end: the script registers itself as a reachable runtime, serves
 * the listing contract the discovery pulls, and its scripted run flows into the observed
 * canvas through the real observation path.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		classes = EmbabelSmithAdminApplication.class)
@ActiveProfiles("demo")
class DemoProfileIT {

	private static final JsonMapper json = JsonMapper.builder().build();

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) throws IOException {
		Path registryDir = Files.createTempDirectory("embabel-smith-demo-it-");
		registry.add("embabel-smith.admin.dir", registryDir::toString);
		registry.add("embabel-smith.admin.probe-interval", () -> "1h");
	}

	@LocalServerPort
	private int port;

	private final RestClient rest = RestClient.builder().build();

	@Test
	void theScriptRegistersAsAReachableRuntime() {
		JsonNode demo = byIdentity(getJson("/api/admin/runtimes"), DemoRunScript.RUNTIME_ID);

		assertThat(demo.path("reachable").asBoolean()).isTrue();
		// The probe extracts the served goal names into the inventory, which carries
		// plain strings.
		List<String> goals = new ArrayList<>();
		demo.path("inventory").path("goals").forEach((goal) -> goals.add(goal.asText()));
		assertThat(goals).contains(DemoRunScript.GOAL, "neverRunGoal");
	}

	@Test
	void theScriptServesTheListingContract() {
		JsonNode runs = getJson("/demo/api/admin/runs");

		assertThat(runs).anySatisfy((run) -> {
			assertThat(run.path("runId").asText()).isEqualTo("run-040");
			assertThat(run.path("status").asText()).isEqualTo("FAILED");
		});
		assertThat(runs).anySatisfy((run) -> assertThat(run.path("status").asText()).isEqualTo("RUNNING"));

		JsonNode steps = getJson("/demo/api/admin/runs/run-040/steps");
		assertThat(steps).hasSize(3);
		assertThat(namesOf(steps)).contains("draftOutline");
	}

	@Test
	void theScriptedRunFlowsIntoTheObservedCanvas() {
		String runId = runningRunId();
		String flowPath = "/api/admin/runtimes/" + DemoRunScript.RUNTIME_ID + "/runs/" + runId + "/flow";

		JsonNode planned = await(() -> getJson(flowPath), (view) -> view.path("planStepCount").asInt() == 5);
		assertThat(planned.path("steps")).isNotEmpty();

		JsonNode advanced = await(() -> getJson(flowPath), (view) -> view.path("completedSteps").asInt() >= 1);
		assertThat(advanced.path("completedSteps").asInt()).isGreaterThanOrEqualTo(1);
	}

	private String runningRunId() {
		JsonNode runs = getJson("/demo/api/admin/runs");
		for (JsonNode run : runs) {
			if ("RUNNING".equals(run.path("status").asText())) {
				return run.path("runId").asText();
			}
		}
		throw new IllegalStateException("The demo script lists no run in flight");
	}

	private JsonNode getJson(String path) {
		String body = this.rest.get().uri("http://localhost:" + this.port + path).retrieve().body(String.class);
		assertThat(body).as("GET %s answers", path).isNotNull();
		return this.json.readTree(body);
	}

	private static JsonNode byIdentity(JsonNode runtimes, String identity) {
		for (JsonNode entry : runtimes) {
			if (identity.equals(entry.path("identity").asText())) {
				return entry;
			}
		}
		throw new AssertionError("No runtime registered as " + identity);
	}

	private static List<String> namesOf(JsonNode array) {
		List<String> names = new ArrayList<>();
		for (JsonNode node : array) {
			names.add(node.path("name").asText());
		}
		return names;
	}

	private static JsonNode await(Supplier<JsonNode> supplier, Predicate<JsonNode> done) {
		long deadline = System.currentTimeMillis() + 20000;
		JsonNode value = supplier.get();
		while (!done.test(value) && System.currentTimeMillis() < deadline) {
			try {
				Thread.sleep(250);
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				break;
			}
			value = supplier.get();
		}
		assertThat(done.test(value)).as("the awaited view arrived within 20s").isTrue();
		return value;
	}

}
