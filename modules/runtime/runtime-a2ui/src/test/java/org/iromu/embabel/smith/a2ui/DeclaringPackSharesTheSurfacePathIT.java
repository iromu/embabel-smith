/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_API_KEY=test",
				"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
				// Pinned against machine-local profile files: the run must fail at this
				// test's endpoint, not at source resolution.
				"embabel-smith.a2ui.source=folder:../../../agent-specs",
				// Action execution retries failures (ActionQos default: 5 attempts, 10s
				// backoff x5); the fake 404 endpoint must fail fast instead.
				"embabel.agent.platform.action-qos.default.max-attempts=1" })
class DeclaringPackSharesTheSurfacePathIT {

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

	@Autowired
	private WebApplicationContext context;

	@Test
	void theDeclaringPackAndAnUndeclaredPackRenderThroughTheOneEndpoint() throws Exception {
		var mvc = MockMvcBuilders.webAppContextSetup(this.context).build();

		// The catalog's declaring pack: the run fails at the dead endpoint, and the
		// surface answers with the run's trace — the declaration rides the run result
		// whatever the outcome.
		var declared = mvc
			.perform(get("/api/run").param("goal", "topicBriefProduced").param("input", "quantum computing"))
			.andExpect(status().isOk())
			.andReturn();

		// The undeclared control travels the same endpoint.
		var undeclared = mvc.perform(get("/api/run").param("goal", "explainerComplete"))
			.andExpect(status().isOk())
			.andReturn();

		// Both answer with the run's three wire messages.
		assertThat(messages(declared)).hasSize(3);
		assertThat(messages(undeclared)).hasSize(3);

		// The declaring pack's run rendered its own trace: the goal it ran, and the
		// failure the dead endpoint produced. The abort is the deploy proof — the run
		// found the goal, planned it and attempted its step at the model endpoint; a
		// pack that failed to validate or ingest would answer with a no-goal or
		// validation message instead.
		var declaredModel = dataModel(declared);
		assertThat(declaredModel.get("goal").asText()).isEqualTo("topicBriefProduced");
		assertThat(declaredModel.get("error").asText()).contains("run aborted").contains("404");

		// The control travelled the same path: deployed, planned, attempted at the same
		// dead endpoint, rendered the same way.
		var undeclaredModel = dataModel(undeclared);
		assertThat(undeclaredModel.get("goal").asText()).isEqualTo("explainerComplete");
		assertThat(undeclaredModel.get("error").asText()).contains("run aborted");
	}

	private static JsonNode messages(MvcResult result) throws Exception {
		return MAPPER.readTree(result.getResponse().getContentAsString());
	}

	private static JsonNode dataModel(MvcResult result) throws Exception {
		return messages(result).get(2).get("updateDataModel").get("value");
	}

}
