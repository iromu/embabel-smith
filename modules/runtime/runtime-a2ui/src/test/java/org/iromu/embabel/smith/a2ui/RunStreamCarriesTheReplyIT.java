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
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

// The whole reply-streaming chain, offline: a fake model endpoint streams its reply in
// chunks, and the A2A stream's progress Messages carry that reply as the draft the surface
// types — before the run's task lands. The endpoint also records whether it was asked for
// a stream at all: a run whose tokens never reached the surface would still answer, but it
// would have answered the blocking way, and this test would fail on that record.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_API_KEY=test",
				"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
				// Pinned against machine-local profile files, as the sibling ITs pin it:
				// the run must reach this test's endpoint, not an ambient one.
				"embabel-smith.source=folder:../../../agent-specs",
				"embabel.agent.platform.action-qos.default.max-attempts=1" })
class RunStreamCarriesTheReplyIT {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	/** The explainer text the fake endpoint streams for the plan's writing step. */
	private static final String EXPLAINER = "Quantum widgets are tiny energy sips that make the impossible ordinary.";

	/** The Basic Catalog's id the offered capabilities name. */
	private static final String CATALOG_ID = "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json";

	// The run's own model call reached the endpoint as a stream — the boot's capability
	// probe ("Say 'test'...") also streams, so it does not count here.
	private static final AtomicBoolean SAW_RUN_STREAM = new AtomicBoolean(false);

	private static volatile HttpServer fakeEndpoint;

	private static synchronized HttpServer fakeEndpoint() throws IOException {
		if (fakeEndpoint == null) {
			HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/", exchange -> {
				try {
					serve(exchange);
				}
				catch (IOException ex) {
					// A client that abandoned the stream: nothing to answer to.
				}
			});
			server.start();
			fakeEndpoint = server;
		}
		return fakeEndpoint;
	}

	// The plan's writing step asks the model for a schema-bound reply — the platform puts
	// the output type's JSON Schema in the prompt — and the fake answers with an object
	// that type binds: the explainer as the message's content. A plain-text call gets the
	// explainer as plain text. Either way the reply streams or blocks as the run asked.
	private static void serve(com.sun.net.httpserver.HttpExchange exchange) throws IOException {
		var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		var streaming = body.contains("\"stream\":true") || body.contains("\"stream\": true");
		if (streaming && !body.contains("Say 'test' to confirm streaming works")) {
			SAW_RUN_STREAM.set(true);
		}
		var content = body.contains("extract three things")
				? "{\"topic\":\"quantum widgets\",\"audience\":\"curious readers\",\"tone\":\"upbeat\"}"
				: structuredReply(body);
		exchange.getResponseHeaders().set("Content-Type", streaming ? "text/event-stream" : "application/json");
		exchange.sendResponseHeaders(200, 0);
		try (OutputStream os = exchange.getResponseBody()) {
			if (streaming) {
				for (var chunk : chunks(content)) {
					writeSse(os, chunkEvent(chunk));
				}
				writeSse(os, stopEvent());
				os.write("data: [DONE]\n\n".getBytes(StandardCharsets.UTF_8));
				os.flush();
			}
			else {
				var completion = "{\"id\":\"chatcmpl-test\",\"object\":\"chat.completion\",\"created\":1734600000,"
						+ "\"model\":\"test-model\",\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\","
						+ "\"content\":\"" + content.replace("\"", "\\\"") + "\"},\"finish_reason\":\"stop\"}],"
						+ "\"usage\":{\"prompt_tokens\":8,\"completion_tokens\":8,\"total_tokens\":16}}";
				os.write(completion.getBytes(StandardCharsets.UTF_8));
			}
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

	private static void writeSse(OutputStream os, String data) throws IOException {
		os.write(("data: " + data + "\n\n").getBytes(StandardCharsets.UTF_8));
		os.flush();
	}

	private static String chunkEvent(String chunk) {
		return "{\"id\":\"chatcmpl-test\",\"object\":\"chat.completion.chunk\",\"created\":1734600000,"
				+ "\"model\":\"test-model\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"" + chunk
				+ "\"},\"finish_reason\":null}]}";
	}

	private static String stopEvent() {
		return "{\"id\":\"chatcmpl-test\",\"object\":\"chat.completion.chunk\",\"created\":1734600000,"
				+ "\"model\":\"test-model\",\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}]}";
	}

	// The reply in pieces, so the surface has something to type as it arrives.
	private static List<String> chunks(String content) {
		var pieces = new ArrayList<String>();
		for (var i = 0; i < content.length(); i += 12) {
			pieces.add(content.substring(i, Math.min(i + 12, content.length())).replace("\"", "\\\""));
		}
		return pieces;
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
	void theRunsStreamCarriesTheReplyAsItIsProduced() throws Exception {
		SAW_RUN_STREAM.set(false);
		var response = stream("req-1", "Explain quantum widgets", true);

		assertThat(response.statusCode()).isEqualTo(200);
		// The run's own model call reached the endpoint as a stream — the streaming path
		// took the tokens rather than the blocking one.
		assertThat(SAW_RUN_STREAM).isTrue();

		var envelopes = sseEvents(response.body());

		// The draft: the writing step's reply text, typed into the surface as the model
		// produced it — the renderer's draft surface reads exactly this field. The
		// structured reply arrives as JSON, and the draft projects its content, so the
		// last draft is the reply text with the envelope nowhere in sight.
		var drafts = draftsOf(envelopes);
		assertThat(drafts).isNotEmpty();
		assertThat(drafts.get(drafts.size() - 1)).isEqualTo(EXPLAINER);

		// The run's answer lands after the drafts: the task, then its terminal status.
		assertThat(envelopes).anyMatch(envelope -> "task".equals(envelope.path("result").path("kind").asText()));
		assertThat(envelopes).anyMatch(envelope -> "status-update".equals(envelope.path("result").path("kind").asText())
				&& envelope.path("result").path("final").asBoolean());
	}

	// The scoping rule on the stream leg: a message that offers no renderer capabilities
	// carries no A2UI payload at all — the progress Messages are text, and the task
	// answers with the plain text artifact.
	@Test
	void theUnofferedStreamCarriesNoA2uiAndAnswersAsText() throws Exception {
		var response = stream("req-2", "Explain quantum widgets", false);

		assertThat(response.statusCode()).isEqualTo(200);

		var envelopes = sseEvents(response.body());
		for (var envelope : envelopes) {
			var result = envelope.path("result");
			if ("message".equals(result.path("kind").asText())) {
				for (var part : result.path("parts")) {
					assertThat(part.path("kind").asText()).isNotEqualTo("data");
				}
			}
		}

		var task = envelopes.stream()
			.filter(envelope -> "task".equals(envelope.path("result").path("kind").asText()))
			.findFirst()
			.orElseThrow();
		var artifact = task.path("result").path("artifacts").get(0);
		assertThat(artifact.path("name").asText()).isEqualTo("output");
		assertThat(artifact.path("parts").get(0).path("kind").asText()).isEqualTo("text");
		assertThat(artifact.path("parts").get(0).path("text").asText()).isNotEmpty();
	}

	// The streaming request: the goal rides the params metadata, the message's text the
	// input, and the offer — when made — the renderer capabilities in the message's
	// metadata.
	private HttpResponse<String> stream(String id, String input, boolean offersA2ui) throws Exception {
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
		root.put("method", "message/stream");
		var params = root.putObject("params");
		params.set("message", message);
		params.putObject("metadata").put("goal", "explainerComplete");
		var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + "/a2a"))
			.header("Content-Type", "application/json")
			.timeout(Duration.ofMinutes(2))
			.POST(HttpRequest.BodyPublishers.ofString(MAPPER.writeValueAsString(root)))
			.build();
		return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
	}

	// The draft text of every progress Message event, in the order the stream carried
	// them: the DataPart's updateComponents names the draft component, and its text is
	// the reply so far.
	private static List<String> draftsOf(List<JsonNode> envelopes) {
		var drafts = new ArrayList<String>();
		for (var envelope : envelopes) {
			var result = envelope.path("result");
			if (!"message".equals(result.path("kind").asText())) {
				continue;
			}
			for (var part : result.path("parts")) {
				if (!"data".equals(part.path("kind").asText())) {
					continue;
				}
				for (var message : part.path("data").path("a2uiMessages")) {
					for (var component : message.path("updateComponents").path("components")) {
						if ("draftText".equals(component.path("id").asText())) {
							drafts.add(component.path("text").asText());
						}
					}
				}
			}
		}
		return drafts;
	}

	private static List<JsonNode> sseEvents(String body) throws Exception {
		var events = new ArrayList<JsonNode>();
		for (var line : body.split("\n")) {
			if (line.startsWith("data:")) {
				var payload = line.substring("data:".length()).strip();
				if (!payload.isEmpty() && !payload.equals("[DONE]")) {
					events.add(MAPPER.readTree(payload));
				}
			}
		}
		return events;
	}

}
