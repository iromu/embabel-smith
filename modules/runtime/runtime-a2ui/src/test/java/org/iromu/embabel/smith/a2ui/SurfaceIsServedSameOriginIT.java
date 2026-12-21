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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The page and its A2A leg answer on the module's one context: the page is served by the
// module that runs the engine, the endpoint the page speaks answers on the same address,
// and a browser needs no cross-origin permission to reach it.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_API_KEY=test",
				"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
				// Pinned against machine-local profile files: the run must fail at this
				// test's endpoint, not at source resolution.
				"embabel-smith.source=folder:../../../agent-specs",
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
		// The bundle's hash moves per build, so the module's own page is recognized by
		// the Vue mount point and the /assets/ prefix its script references.
		mvc.perform(get("/index.html"))
			.andExpect(status().isOk())
			.andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"app\"")))
			.andExpect(content().string(org.hamcrest.Matchers.containsString("/assets/index-")));
	}

	@Test
	void theA2aEndpointAnswersOnTheSameContextAsThePage() throws Exception {
		var mvc = MockMvcBuilders.webAppContextSetup(this.context).build();
		// The run fails at the dead endpoint, and the task answers with the failure —
		// the endpoint the page speaks is the module's A2A leg, on the page's own
		// context.
		var body = """
				{"jsonrpc":"2.0","id":"req-1","method":"message/send","params":{"message":{"kind":"message",
				"role":"user","parts":[{"kind":"text","text":"explain quantum computing"}],"messageId":"msg-1"},
				"metadata":{"goal":"explainerComplete"}}}
				""";
		mvc.perform(post("/a2a").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.kind").value("task"))
			.andExpect(jsonPath("$.result.status.state").value("failed"))
			.andExpect(jsonPath("$.result.status.message.parts[0].text").value(containsString("run aborted")));
	}

	@Test
	void noCrossOriginPermissionIsGranted() throws Exception {
		var mvc = MockMvcBuilders.webAppContextSetup(this.context).build();
		// The page and the A2A endpoint share the module's one address, so a browser
		// needs no cross-origin permission to call the endpoint. A cross-origin
		// configuration would answer this preflight with Access-Control-Allow-Origin; the
		// module adds none, because the surface and its run requests are same-origin.
		mvc.perform(options("/a2a").header(HttpHeaders.ORIGIN, "http://foreign.example")
			.header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
			.andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
	}

}
