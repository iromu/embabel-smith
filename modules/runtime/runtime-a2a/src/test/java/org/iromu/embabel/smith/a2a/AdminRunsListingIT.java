/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.sun.net.httpserver.HttpServer;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The listing endpoint as an admin observer sees it: runs progress through it live, and a
 * refusal the platform never turned into a process still appears in it.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = A2aTestApplication.class,
		properties = { "spring.main.web-application-type=SERVLET", "embabel-smith.a2a.enabled=true",
				"embabel-smith.admin-client.enabled=true", "OPENAI_CUSTOM_API_KEY=sk-a2a-test",
				"OPENAI_CUSTOM_MODELS=a2a-test-model", "embabel.models.default-llm=a2a-test-model",
				// Action execution retries failures (ActionQos default: 5 attempts, 10s
				// backoff x5); the delayed endpoint must fail fast instead.
				"embabel.agent.platform.action-qos.default.max-attempts=1",
				// The LLM invocation layer retries a failed call on its own counter
				// (default 10); one delayed attempt already keeps the run observably in
				// flight, so the counter comes down to one and the run ends soon after.
				"embabel.agent.platform.llm-operations.data-binding.max-attempts=1" })
class AdminRunsListingIT {

	private static final Path TRACE_DIR = createTempDir("embabel-smith-admin-listing-trace-");

	private static final Path LIBRARY = A2aTestPacks.library(createTempDir("embabel-smith-admin-listing-lib-"),
			A2aTestPacks.EXPLAIN, A2aTestPacks.SHELL);

	/**
	 * Delays every model call, so a run is observably in flight while the listing is
	 * polled.
	 */
	private static volatile HttpServer slowEndpoint;

	@LocalServerPort
	private int port;

	@Autowired
	private AgentSpecRunService runService;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("embabel-smith.trace-dir", TRACE_DIR::toString);
		registry.add("embabel-smith.source", () -> "folder:" + LIBRARY);
		registry.add("OPENAI_CUSTOM_BASE_URL", () -> {
			try {
				return "http://127.0.0.1:" + slowEndpoint().getAddress().getPort() + "/v1";
			}
			catch (IOException e) {
				throw new IllegalStateException(e);
			}
		});
	}

	@AfterAll
	static void stopSlowEndpoint() throws IOException {
		if (slowEndpoint != null) {
			slowEndpoint.stop(0);
		}
	}

	@Test
	void aRunRefusedByItsTierListsAsRefusedWithTheTierInTheReason() {
		var result = this.runService.run("folder:" + LIBRARY, "cliDone", "ls", null, TrustTier.STANDARD);

		assertThat(result.success()).isFalse();
		var entry = entryFor("cliDone", listing());
		assertThat(entry.path("status").asText()).isEqualTo("REFUSED");
		assertThat(entry.path("refusalReason").asText()).contains("Run blocked by trust tier").contains("standard");
	}

	@Test
	void anInFlightRunListsAsRunningAndKeepsItsTerminalOutcome() throws Exception {
		var runThread = new Thread(
				() -> this.runService.run("folder:" + LIBRARY, "explainDone", "explain it", null, TrustTier.HIGH));
		runThread.start();
		boolean sawRunning = awaitRunningOn("explainDone");
		runThread.join();

		assertThat(sawRunning).as("the run was observably in flight").isTrue();
		assertThat(entryFor("explainDone", listing()).path("status").asText()).isEqualTo("FAILED");
	}

	private boolean awaitRunningOn(String goal) throws InterruptedException {
		long deadline = System.currentTimeMillis() + 15_000;
		while (System.currentTimeMillis() < deadline) {
			for (var entry : listing()) {
				if (goal.equals(entry.path("goal").asText()) && "RUNNING".equals(entry.path("status").asText())) {
					return true;
				}
			}
			Thread.sleep(100);
		}
		return false;
	}

	private List<JsonNode> listing() {
		var response = new A2aClient(this.port).get("/api/admin/runs");
		assertThat(response.statusCode()).isEqualTo(200);
		List<JsonNode> entries = new ArrayList<>();
		A2aClient.json(response.body()).forEach(entries::add);
		return entries;
	}

	private static JsonNode entryFor(String goal, List<JsonNode> listing) {
		return listing.stream()
			.filter((entry) -> goal.equals(entry.path("goal").asText()))
			.findFirst()
			.orElseThrow(() -> new AssertionError("No listing entry for goal " + goal + " in " + listing));
	}

	private static synchronized HttpServer slowEndpoint() throws IOException {
		if (slowEndpoint == null) {
			HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/", exchange -> {
				try {
					Thread.sleep(3000);
				}
				catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
				}
				byte[] body = "not found".getBytes();
				exchange.getResponseHeaders().set("Content-Type", "application/json");
				exchange.sendResponseHeaders(404, body.length);
				try (OutputStream os = exchange.getResponseBody()) {
					os.write(body);
				}
			});
			server.start();
			slowEndpoint = server;
		}
		return slowEndpoint;
	}

	private static Path createTempDir(String prefix) {
		try {
			return Files.createTempDirectory(prefix);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Cannot create the test directory " + prefix, ex);
		}
	}

}
