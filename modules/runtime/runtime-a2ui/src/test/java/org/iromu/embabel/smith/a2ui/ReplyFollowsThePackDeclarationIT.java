/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The AG-UI reply contract: a run answers through the pack's presentation declaration —
 * the widget's surface event when the pack declares one, a text reply when it does not.
 * Both runs fail at the dead model endpoint; the declaration rides the run result
 * whatever the outcome, so the contract is observable on a failed run too.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_API_KEY=test",
				"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
				// Pinned against machine-local profile files: the run must fail at this
				// test's endpoint, not at source resolution.
				"embabel-smith.source=folder:../../../agent-specs",
				// Action execution retries failures (ActionQos default: 5 attempts, 10s
				// backoff x5); the fake 404 endpoint must fail fast instead.
				"embabel.agent.platform.action-qos.default.max-attempts=1" })
class ReplyFollowsThePackDeclarationIT {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	/** Serves 404 on a random port so model calls fail fast without SDK retry backoff. */
	private static volatile HttpServer fakeEndpoint;

	private static synchronized HttpServer fakeEndpoint() throws IOException {
		if (fakeEndpoint == null) {
			HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/", exchange -> {
				byte[] body = "not found".getBytes();
				exchange.getResponseHeaders().set("Content-Type", "application/json");
				exchange.sendResponseHeaders(404, body.length);
				try (OutputStream os = exchange.getResponseBody()) {
					os.write(body);
				}
			});
			server.start();
			fakeEndpoint = server;
		}
		return fakeEndpoint;
	}

	@AfterAll
	static void stopFakeEndpoint() throws IOException {
		if (fakeEndpoint != null) {
			fakeEndpoint.stop(0);
		}
	}

	/** Points the model endpoint at the fake server, overriding any ambient endpoint. */
	@DynamicPropertySource
	static void fakeEndpointUrl(DynamicPropertyRegistry registry) {
		registry.add("OPENAI_CUSTOM_BASE_URL", () -> {
			try {
				return "http://127.0.0.1:" + fakeEndpoint().getAddress().getPort() + "/v1";
			}
			catch (IOException e) {
				throw new IllegalStateException(e);
			}
		});
	}

	@LocalServerPort
	private int port;

	@Test
	void theDeclaringPackAnswersWithASurfaceEvent() throws Exception {
		var events = run("surface-run", "topicBriefProduced", "quantum computing");
		assertThat(events).anyMatch(event -> "ACTIVITY_SNAPSHOT".equals(event.path("type").asText())
				&& "a2ui-surface".equals(event.path("activityType").asText()));
		assertThat(events).noneMatch(event -> event.path("type").asText().startsWith("TEXT_MESSAGE"));
	}

	@Test
	void theUndeclaredPackAnswersWithATextReply() throws Exception {
		var events = run("text-run", "explainerComplete", "explain quantum computing");
		assertThat(events).anyMatch(event -> "TEXT_MESSAGE_START".equals(event.path("type").asText())
				&& "assistant".equals(event.path("role").asText()));
		assertThat(events).anyMatch(event -> "TEXT_MESSAGE_CONTENT".equals(event.path("type").asText())
				&& event.path("delta").asText().contains("run aborted"));
		assertThat(events).anyMatch(event -> "TEXT_MESSAGE_END".equals(event.path("type").asText()));
		assertThat(events).noneMatch(event -> "ACTIVITY_SNAPSHOT".equals(event.path("type").asText()));
	}

	// POSTs a run and reads the SSE stream to its end: the run fails at the dead
	// endpoint,
	// the stream completes, and every event the controller sent is one data line.
	private List<JsonNode> run(String runId, String goal, String input) throws Exception {
		var body = MAPPER.createObjectNode();
		body.put("threadId", runId + "-thread");
		body.put("runId", runId);
		body.putArray("messages").addObject().put("role", "user").put("content", input);
		body.putObject("forwardedProps").put("goal", goal);
		var request = HttpRequest
			.newBuilder(URI.create("http://localhost:" + this.port + "/api/agui/agent/default/run"))
			.header("Content-Type", "application/json")
			.timeout(Duration.ofMinutes(2))
			.POST(HttpRequest.BodyPublishers.ofString(body.toString()))
			.build();
		HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
		var events = new ArrayList<JsonNode>();
		for (String line : response.body().split("\n")) {
			if (line.startsWith("data:")) {
				events.add(MAPPER.readTree(line.substring("data:".length())));
			}
		}
		return events;
	}

}
