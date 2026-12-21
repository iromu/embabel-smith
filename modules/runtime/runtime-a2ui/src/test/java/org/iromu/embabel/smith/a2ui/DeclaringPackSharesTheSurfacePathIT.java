/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The declaring pack and an undeclared pack travel the one A2A endpoint: both goals are
// found, planned and attempted at the model endpoint — the abort is the deploy proof —
// while a goal the source exports nowhere is refused before any of that.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_API_KEY=test",
				"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
				// Pinned against machine-local profile files: the run must fail at this
				// test's endpoint, not at source resolution.
				"embabel-smith.source=folder:../../../agent-specs",
				// Action execution retries failures (ActionQos default: 5 attempts, 10s
				// backoff x5); the fake 404 endpoint must fail fast instead.
				"embabel.agent.platform.action-qos.default.max-attempts=1" })
class DeclaringPackSharesTheSurfacePathIT {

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

	@Autowired
	private WebApplicationContext context;

	@Test
	void theDeclaringPackAndAnUndeclaredPackRunThroughTheOneEndpoint() throws Exception {
		var mvc = MockMvcBuilders.webAppContextSetup(this.context).build();

		// The catalog's declaring pack: the run fails at the dead endpoint, and the task
		// answers with the run's abort — the goal was found, planned and attempted at the
		// model endpoint. A pack that failed to validate or ingest would answer with a
		// no-goal message instead.
		mvc.perform(send("req-declared", "topicBriefProduced", "quantum computing"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.kind").value("task"))
			.andExpect(jsonPath("$.result.status.state").value("failed"))
			.andExpect(jsonPath("$.result.status.message.parts[0].text")
				.value(org.hamcrest.Matchers.allOf(containsString("run aborted"), containsString("404"))));

		// The undeclared control travels the same endpoint: deployed, planned, attempted
		// at the same dead endpoint.
		mvc.perform(send("req-undeclared", "explainerComplete", "explain quantum computing"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.status.state").value("failed"))
			.andExpect(jsonPath("$.result.status.message.parts[0].text").value(containsString("run aborted")));

		// The differential: a goal the source exports nowhere is refused before the run —
		// the refusal names the goal, not an abort.
		mvc.perform(send("req-unknown", "notARealGoal", "anything"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.status.state").value("failed"))
			.andExpect(jsonPath("$.result.status.message.parts[0].text").value(containsString("No goal named")));
	}

	@Test
	void theCardOffersExactlyTheGoalsTheEndpointRuns() throws Exception {
		var mvc = MockMvcBuilders.webAppContextSetup(this.context).build();
		// The card's skill list and the run gate read the one source, so the goals this
		// endpoint runs are the goals the card offers — the declaring pack's goal
		// included.
		mvc.perform(get("/a2a/.well-known/agent.json"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.skills[*].id", org.hamcrest.Matchers.hasItem("topicBriefProduced")))
			.andExpect(jsonPath("$.skills[*].id", org.hamcrest.Matchers.hasItem("explainerComplete")));
	}

	private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder send(String id,
			String goal, String input) {
		var body = """
				{"jsonrpc":"2.0","id":"%s","method":"message/send","params":{"message":{"kind":"message",
				"role":"user","parts":[{"kind":"text","text":"%s"}],"messageId":"msg-%s"},
				"metadata":{"goal":"%s"}}}
				""".formatted(id, input, id, goal);
		return post("/a2a").contentType(MediaType.APPLICATION_JSON).content(body);
	}

}
