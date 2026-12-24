/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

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

/**
 * The messaging endpoint reaches the engine: a message activity posted to /api/messages
 * comes back as an echoed reply activity — the run's report carried in the Adaptive Card
 * the surface renders — and the run itself fails at the fake model endpoint rather than
 * anywhere before it. The single-pack source is the repo's arithmetic pack copied into
 * this module's target, so a goal-less message has exactly one goal to run and reaches
 * the model.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_API_KEY=test",
				"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
				"embabel-smith.msteams.greeting=hello-from-the-runtime",
				// Action execution retries failures; the fake 404 endpoint must fail
				// fast.
				"embabel.agent.platform.action-qos.default.max-attempts=1" })
class MessagesControllerIT {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static final Path SINGLE_PACK_SOURCE = Path.of("target", "msteams-it-specs");

	/** Serves 404 on a random port so model calls fail fast without SDK retry backoff. */
	private static volatile HttpServer fakeEndpoint;

	private static synchronized HttpServer fakeEndpoint() throws IOException {
		if (fakeEndpoint == null) {
			var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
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

	static {
		copyArithmeticPack();
	}

	@AfterAll
	static void stopFakeEndpoint() throws IOException {
		if (fakeEndpoint != null) {
			fakeEndpoint.stop(0);
		}
	}

	/** Points the model endpoint at the fake server and the source at the copied pack. */
	@DynamicPropertySource
	static void testWiring(DynamicPropertyRegistry registry) {
		registry.add("OPENAI_CUSTOM_BASE_URL", () -> {
			try {
				return "http://127.0.0.1:" + fakeEndpoint().getAddress().getPort() + "/v1";
			}
			catch (IOException e) {
				throw new IllegalStateException(e);
			}
		});
		registry.add("embabel-smith.source", () -> "folder:" + SINGLE_PACK_SOURCE.toAbsolutePath());
		registry.add("embabel-smith.trace-dir",
				() -> Path.of("target", "msteams-it-traces").toAbsolutePath().toString());
	}

	@LocalServerPort
	private int port;

	@Test
	void aMessageActivityComesBackAsAnEchoedCardReply() throws Exception {
		var replies = post("""
				{
				  "type": "message",
				  "id": "act-it-1",
				  "channelId": "msteams",
				  "from": {"id": "user-it", "name": "Alex"},
				  "recipient": {"id": "bot-it", "name": "Smith"},
				  "conversation": {"id": "convo-it", "conversationType": "personal"},
				  "text": "what is 2+2"
				}""");

		assertThat(replies).hasSize(1);
		var reply = replies.get(0);
		assertThat(reply.path("type").asText()).isEqualTo("message");
		assertThat(reply.path("conversation").path("id").asText()).isEqualTo("convo-it");
		assertThat(reply.path("from").path("id").asText()).isEqualTo("bot-it");
		assertThat(reply.path("recipient").path("id").asText()).isEqualTo("user-it");
		var card = reply.path("attachments").get(0);
		assertThat(card.path("contentType").asText()).isEqualTo(AdaptiveCards.CONTENT_TYPE);
		assertThat(card.path("content").path("body").get(0).path("text").asText()).isNotBlank();
	}

	@Test
	void aConversationUpdateThatAddedTheBotEarnsTheGreeting() throws Exception {
		var replies = post("""
				{
				  "type": "conversationUpdate",
				  "id": "act-it-2",
				  "channelId": "msteams",
				  "recipient": {"id": "bot-it", "name": "Smith"},
				  "conversation": {"id": "convo-it"},
				  "membersAdded": [{"id": "bot-it", "name": "Smith"}]
				}""");

		assertThat(replies).hasSize(1);
		assertThat(replies.get(0).path("attachments").get(0).path("content").path("body").get(0).path("text").asText())
			.isEqualTo("hello-from-the-runtime");
	}

	@Test
	void aCardActionInvokeRunsTheMessageItCarries() throws Exception {
		var replies = post("""
				{
				  "type": "invoke",
				  "id": "act-it-3",
				  "channelId": "msteams",
				  "name": "adaptiveCard/action",
				  "from": {"id": "user-it", "name": "Alex"},
				  "recipient": {"id": "bot-it", "name": "Smith"},
				  "conversation": {"id": "convo-it"},
				  "value": {"message": "what is 2+2"}
				}""");

		assertThat(replies).hasSize(1);
		assertThat(replies.get(0).path("type").asText()).isEqualTo("message");
	}

	private List<JsonNode> post(String activity) throws Exception {
		var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + "/api/messages"))
			.timeout(Duration.ofMinutes(2))
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(activity))
			.build();
		var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
		assertThat(response.statusCode()).isEqualTo(200);
		var replies = new ArrayList<JsonNode>();
		for (JsonNode reply : MAPPER.readTree(response.body()).path("activities")) {
			replies.add(reply);
		}
		return replies;
	}

	// The repo's arithmetic pack, copied whole into this module's target under its own
	// name: the folder source reads immediate subdirectories as packs, so the copy lands
	// as one pack holding one goal, and a goal-less message has exactly one goal to run.
	private static void copyArithmeticPack() {
		try {
			var pack = Path.of("..", "..", "..", "agent-specs", "arithmetic");
			if (!Files.isDirectory(pack)) {
				throw new IllegalStateException("the arithmetic pack is not at " + pack.toAbsolutePath());
			}
			deleteRecursively(SINGLE_PACK_SOURCE);
			try (var paths = Files.walk(pack)) {
				for (var path : paths.toList()) {
					var target = SINGLE_PACK_SOURCE.resolve("arithmetic").resolve(pack.relativize(path).toString());
					if (Files.isDirectory(path)) {
						Files.createDirectories(target);
					}
					else {
						Files.createDirectories(target.getParent());
						Files.copy(path, target, StandardCopyOption.REPLACE_EXISTING);
					}
				}
			}
		}
		catch (IOException ex) {
			throw new IllegalStateException("the arithmetic pack could not be copied for the IT", ex);
		}
	}

	private static void deleteRecursively(Path root) throws IOException {
		if (!Files.exists(root)) {
			return;
		}
		try (var paths = Files.walk(root)) {
			for (var path : paths.sorted(Comparator.reverseOrder()).toList()) {
				Files.delete(path);
			}
		}
	}

}
