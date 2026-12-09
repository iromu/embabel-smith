/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;

import com.sun.net.httpserver.HttpServer;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A dispatched action maps to a new run. The action's message and resolved selections
 * become the run's input, and the run that answers is a fresh one — it carries its own
 * identifier — not a resume of the run that produced the surface.
 *
 * <p>
 * The boot is offline: the model endpoint is a local server answering 404, so the run
 * fails at the model call and still renders its trace — the input the action carried is
 * what the test reads back.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_API_KEY=test",
				"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
				// Action execution retries failures (ActionQos default: 5 attempts, 10s
				// backoff x5); the fake 404 endpoint must fail fast instead.
				"embabel.agent.platform.action-qos.default.max-attempts=1" })
class ActionStartsANewRunIT {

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
	void anActionStartsANewRunCarryingItsInput() throws Exception {
		var mvc = MockMvcBuilders.webAppContextSetup(this.context).build();

		// The run that produced the surface reaches the model and fails there, but its
		// trace
		// record — and so its surface identifier — is already fixed.
		var original = mvc.perform(get("/api/run").param("goal", "explainerComplete"))
			.andExpect(status().isOk())
			.andReturn();

		// A dispatched action: its message and resolved selections become the new run's
		// input,
		// and the goal travels as the metadata key the A2A handler reads.
		var followUp = mvc
			.perform(post("/api/action").contentType(MediaType.APPLICATION_JSON)
				.content(
						"""
								{"userMessage":"explain the widget","context":{"topic":"quantum-widget"},"metadata":{"goal":"explainerComplete"}}
								"""))
			.andExpect(status().isOk())
			.andReturn();

		// A new run, not a resume: the action's run carries its own identifier.
		assertThat(surfaceId(followUp)).isNotEqualTo(surfaceId(original));

		// The action's message and resolved selection reached the run's input.
		var rendered = followUp.getResponse().getContentAsString();
		assertThat(rendered).contains("explain the widget");
		assertThat(rendered).contains("quantum-widget");
	}

	private static String surfaceId(MvcResult result) throws Exception {
		var messages = MAPPER.readTree(result.getResponse().getContentAsString());
		return messages.get(0).get("createSurface").get("surfaceId").asText();
	}

}
