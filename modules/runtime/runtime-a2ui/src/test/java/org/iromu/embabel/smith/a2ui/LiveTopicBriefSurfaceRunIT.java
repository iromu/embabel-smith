/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import static org.assertj.core.api.Assertions.assertThat;

// The declared pack run against the live model, over the A2A leg: the dispatched action's
// context is the run's input, the run completes, and the surface's data model carries the
// goal, the input, the brief the model wrote, and the step that wrote it.
// Pinned so no machine-local profile file can redirect the run off the catalog it executes
// against.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.main.web-application-type=SERVLET", "embabel-smith.source=folder:../../../agent-specs" })
@Tag("live")
@EnabledIfEnvironmentVariable(named = "OPENAI_CUSTOM_BASE_URL", matches = ".+")
class LiveTopicBriefSurfaceRunIT {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	/**
	 * The Basic Catalog's id — the one the extension's params name and the emitter
	 * composes.
	 */
	private static final String CATALOG_ID = "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json";

	@LocalServerPort
	private int port;

	@Test
	void theActionRunsTheDeclaredPackAgainstTheLiveModel() throws Exception {
		var message = MAPPER.createObjectNode();
		message.put("kind", "message");
		message.put("role", "user");
		var dataPart = message.putArray("parts").addObject();
		dataPart.put("kind", "data");
		dataPart.putObject("data")
			.putArray("a2uiMessages")
			.addObject()
			.put("version", "1.0")
			.putObject("action")
			.put("name", "submit")
			.putObject("context")
			.put("topic", "quantum computing");
		dataPart.putObject("metadata").put("mimeType", "application/a2ui+json");
		message.put("messageId", "msg-live");
		message.putObject("metadata")
			.putObject("a2uiRendererCapabilities")
			.putObject("1.0")
			.putArray("supportedCatalogIds")
			.add(CATALOG_ID);
		var root = MAPPER.createObjectNode();
		root.put("jsonrpc", "2.0");
		root.put("id", "req-live");
		root.put("method", "message/send");
		var params = root.putObject("params");
		params.set("message", message);
		params.putObject("metadata").put("goal", "topicBriefProduced");

		var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + "/a2a"))
			.header("Content-Type", "application/json")
			.timeout(Duration.ofMinutes(5))
			.POST(HttpRequest.BodyPublishers.ofString(MAPPER.writeValueAsString(root)))
			.build();
		var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

		assertThat(response.statusCode()).isEqualTo(200);
		var result = MAPPER.readTree(response.body()).path("result");
		assertThat(result.path("kind").asText()).isEqualTo("task");
		assertThat(result.path("status").path("state").asText()).isEqualTo("completed");

		var surface = result.path("artifacts").get(0);
		assertThat(surface.path("name").asText()).isEqualTo("a2ui-surface");
		var part = surface.path("parts").get(0);
		assertThat(part.path("kind").asText()).isEqualTo("data");
		assertThat(part.path("metadata").path("mimeType").asText()).isEqualTo("application/a2ui+json");
		var messages = part.path("data").path("a2uiMessages");
		assertThat(messages).hasSize(3);

		var surfaceId = messages.get(0).path("createSurface").path("surfaceId").asText();
		assertThat(surfaceId).isEqualTo(result.path("id").asText());
		assertThat(messages.get(1).path("updateComponents").path("surfaceId").asText()).isEqualTo(surfaceId);
		assertThat(messages.get(2).path("updateDataModel").path("surfaceId").asText()).isEqualTo(surfaceId);

		var value = messages.get(2).path("updateDataModel").path("value");
		assertThat(value.path("goal").asText()).isEqualTo("topicBriefProduced");
		assertThat(value.path("input").asText()).contains("quantum computing");
		assertThat(value.path("output").asText()).isNotBlank();
		assertThat(value.has("error")).isFalse();

		var steps = value.path("steps");
		assertThat(steps).hasSize(1);
		assertThat(steps.get(0).path("name").asText()).isEqualTo("writeBrief");
		assertThat(steps.get(0).path("status").asText()).isEqualTo("completed");
		assertThat(steps.get(0).path("durationMs").asLong()).isPositive();
	}

}
