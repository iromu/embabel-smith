/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import com.fasterxml.jackson.databind.ObjectMapper;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The A2A reply contract: the extension's scoping rule — a turn whose message offers
// renderer capabilities for the version answers with the run's A2UI surface as the task's
// DataPart artifact, a turn that offers none answers with plain text. The pack's
// presentation declaration rides inside the surface: the declaring pack renders its
// declared flow, an undeclared pack renders the surface's default. Unlike the sibling ITs,
// the fake endpoint answers, so these runs succeed and the answer artifacts exist.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_API_KEY=test",
				"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
				// Pinned against machine-local profile files: the run must reach this
				// test's endpoint, not an ambient one.
				"embabel-smith.source=folder:../../../agent-specs",
				// Action execution retries failures (ActionQos default: 5 attempts, 10s
				// backoff x5); a fake that cannot bind must fail fast instead.
				"embabel.agent.platform.action-qos.default.max-attempts=1" })
class ReplyFollowsTheRendererOfferIT {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	/**
	 * The Basic Catalog's id — the one the extension's params name and the emitter
	 * composes.
	 */
	private static final String CATALOG_ID = "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json";

	/** The explainer text the fake endpoint answers with for the plan's writing step. */
	private static final String EXPLAINER = "Quantum widgets are tiny energy sips that make the impossible ordinary.";

	/** Answers the plan's model calls on a random port, so the runs succeed. */
	private static volatile HttpServer fakeEndpoint;

	private static synchronized HttpServer fakeEndpoint() throws IOException {
		if (fakeEndpoint == null) {
			HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/", exchange -> {
				try {
					serve(exchange);
				}
				catch (IOException ex) {
					// A client that abandoned the call: nothing to answer to.
				}
			});
			server.start();
			fakeEndpoint = server;
		}
		return fakeEndpoint;
	}

	// The plan's writing step asks the model for a schema-bound reply — the platform puts
	// the output type's JSON Schema in the prompt — and the fake answers with an object
	// that type binds: the explainer as the message's content. The extraction step gets
	// the extracted brief. A plain-text call gets the explainer as plain text.
	private static void serve(com.sun.net.httpserver.HttpExchange exchange) throws IOException {
		var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		var content = body.contains("extract three things")
				? "{\"topic\":\"quantum widgets\",\"audience\":\"curious readers\",\"tone\":\"upbeat\"}"
				: structuredReply(body);
		exchange.getResponseHeaders().set("Content-Type", "application/json");
		exchange.sendResponseHeaders(200, 0);
		try (OutputStream os = exchange.getResponseBody()) {
			var completion = "{\"id\":\"chatcmpl-test\",\"object\":\"chat.completion\",\"created\":1734600000,"
					+ "\"model\":\"test-model\",\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\","
					+ "\"content\":\"" + content.replace("\"", "\\\"") + "\"},\"finish_reason\":\"stop\"}],"
					+ "\"usage\":{\"prompt_tokens\":8,\"completion_tokens\":8,\"total_tokens\":16}}";
			os.write(completion.getBytes(StandardCharsets.UTF_8));
		}
	}

	// A call whose prompt carries a JSON Schema instance is a structured-output call: the
	// run's converter binds the reply to the goal's type, so the fake answers with the
	// message JSON that type accepts — the explainer rides as the content.
	private static String structuredReply(String body) {
		if (!body.contains("JSON Schema instance your output must adhere to:")) {
			return EXPLAINER;
		}
		return "{\"role\":\"assistant\",\"content\":\"" + EXPLAINER + "\"}";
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
	void theOfferedRendererReceivesTheDeclaredSurface() throws Exception {
		var mvc = MockMvcBuilders.webAppContextSetup(this.context).build();
		var response = mvc.perform(send("req-declared", "topicBriefProduced", "quantum computing", true))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.kind").value("task"))
			.andExpect(jsonPath("$.result.status.state").value("completed"))
			.andExpect(jsonPath("$.result.artifacts[0].name").value("a2ui-surface"))
			.andExpect(jsonPath("$.result.artifacts[0].parts[0].kind").value("data"))
			.andExpect(jsonPath("$.result.artifacts[0].parts[0].metadata.mimeType").value("application/a2ui+json"))
			.andExpect(jsonPath("$.result.artifacts[0].parts[0].data.a2uiMessages")
				.value(org.hamcrest.Matchers.hasSize(3)))
			.andReturn();

		var result = MAPPER.readTree(response.getResponse().getContentAsString()).path("result");
		// The declared flow's surface is the run's: the detail flow names its surface by
		// the run id, and the data model carries the goal that ran.
		var messages = result.path("artifacts").get(0).path("parts").get(0).path("data").path("a2uiMessages");
		assertThat(messages.get(0).path("createSurface").path("surfaceId").asText())
			.isEqualTo(result.path("id").asText());
		assertThat(messages.get(2).path("updateDataModel").path("value").path("goal").asText())
			.isEqualTo("topicBriefProduced");
	}

	@Test
	void theUndeclaredPackRendersThroughTheDefaultFlow() throws Exception {
		var mvc = MockMvcBuilders.webAppContextSetup(this.context).build();
		// The undeclared control travels the same offer: the surface answers through the
		// surface's default flow, with its own goal in the data model.
		mvc.perform(send("req-undeclared", "explainerComplete", "explain quantum computing", true))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.status.state").value("completed"))
			.andExpect(jsonPath("$.result.artifacts[0].name").value("a2ui-surface"))
			.andExpect(jsonPath("$.result.artifacts[0].parts[0].data.a2uiMessages")
				.value(org.hamcrest.Matchers.hasSize(3)))
			.andExpect(jsonPath("$.result.artifacts[0].parts[0].data.a2uiMessages[2].updateDataModel.value.goal")
				.value("explainerComplete"));
	}

	@Test
	void theUnofferedTurnAnswersWithText() throws Exception {
		var mvc = MockMvcBuilders.webAppContextSetup(this.context).build();
		// The scoping rule: the same goal, the same fake, a message that offers no
		// renderer capabilities — the run answers as plain text, not a surface.
		mvc.perform(send("req-text", "explainerComplete", "explain quantum computing", false))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.status.state").value("completed"))
			.andExpect(jsonPath("$.result.artifacts[0].name").value("output"))
			.andExpect(jsonPath("$.result.artifacts[0].parts[0].kind").value("text"))
			.andExpect(jsonPath("$.result.artifacts[0].parts[0].text")
				.value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.emptyString())));
	}

	private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder send(String id,
			String goal, String input, boolean offersA2ui) throws Exception {
		var message = MAPPER.createObjectNode();
		message.put("kind", "message");
		message.put("role", "user");
		message.put("messageId", "msg-" + id);
		message.putArray("parts").addObject().put("kind", "text").put("text", input);
		if (offersA2ui) {
			message.putObject("metadata")
				.putObject("a2uiRendererCapabilities")
				.putObject("1.0")
				.putArray("supportedCatalogIds")
				.add(CATALOG_ID);
		}
		var root = MAPPER.createObjectNode();
		root.put("jsonrpc", "2.0");
		root.put("id", id);
		root.put("method", "message/send");
		var params = root.putObject("params");
		params.set("message", message);
		params.putObject("metadata").put("goal", goal);
		return post("/a2a").contentType(MediaType.APPLICATION_JSON).content(MAPPER.writeValueAsString(root));
	}

}
