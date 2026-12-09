/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The surface is served from the module's own address with the engine running in-process,
 * so the page and a run request from it are same-origin and need no cross-origin
 * permission. This boots the module's own application — the one that serves the page and
 * runs the engine — and checks the two halves of that claim: the page and the run
 * endpoint answer on the one context, and a cross-origin request is granted nothing.
 *
 * <p>
 * The boot is offline: the model endpoint is a local server answering 404, so the OpenAI
 * SDK fails fast and no live model is needed. A run that reaches the model fails there
 * and renders its reason, which is what the run-endpoint case checks.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_API_KEY=test",
				"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
				// Action execution retries failures (ActionQos default: 5 attempts, 10s
				// backoff x5); the fake 404 endpoint must fail fast instead.
				"embabel.agent.platform.action-qos.default.max-attempts=1" })
class SurfaceIsServedSameOriginIT {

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
	void thePageIsServedByTheModuleThatRunsTheEngine() throws Exception {
		var mvc = MockMvcBuilders.webAppContextSetup(this.context).build();
		mvc.perform(get("/index.html"))
			.andExpect(status().isOk())
			.andExpect(content().string(org.hamcrest.Matchers.containsString("renderer-bundle.js")));
	}

	@Test
	void theRunEndpointAnswersOnTheSameContextAsThePage() throws Exception {
		var mvc = MockMvcBuilders.webAppContextSetup(this.context).build();
		// The run endpoint is reached on the same context that serves the page, which is
		// what makes the request same-origin: no second service, no cross-origin grant.
		// The goal reaches the model call, which the inert endpoint answers with a 404,
		// so
		// the run fails there; the endpoint still returns its wire messages — a run that
		// produced nothing renders its reason — proving the path end to end without a
		// live
		// model.
		mvc.perform(get("/api/run").param("goal", "explainerComplete"))
			.andExpect(status().isOk())
			.andExpect(content().string(org.hamcrest.Matchers.containsString("createSurface")));
	}

	@Test
	void noCrossOriginPermissionIsGranted() throws Exception {
		var mvc = MockMvcBuilders.webAppContextSetup(this.context).build();
		// The page and the run endpoint share the module's one address, so a browser
		// needs
		// no cross-origin permission to call the endpoint. A cross-origin configuration
		// would answer this preflight with Access-Control-Allow-Origin; the module adds
		// none, because the surface and its run requests are same-origin.
		mvc.perform(options("/api/run").header(HttpHeaders.ORIGIN, "http://foreign.example")
			.header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
			.andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
	}

}
