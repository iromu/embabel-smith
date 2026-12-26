/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = A2aTestApplication.class,
		properties = { "embabel-smith.a2a.enabled=true", "spring.main.web-application-type=SERVLET",
				"OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=sk-a2a-test",
				"OPENAI_CUSTOM_MODELS=a2a-test-model", "embabel.models.default-llm=a2a-test-model", })
class A2aDeviationRecordIT {

	private static final Path LIBRARY = A2aTestPacks.library(createTempDir("embabel-smith-a2a-deviation-lib-"),
			A2aTestPacks.EXTRACT);

	@LocalServerPort
	private int port;

	@DynamicPropertySource
	static void endpoint(DynamicPropertyRegistry registry) {
		registry.add("embabel-smith.source", () -> "folder:" + LIBRARY);
	}

	/**
	 * The endpoint answers any method the facade does not route with the JSON-RPC
	 * method-not-found error over HTTP 200 — the library's 500 deviation is gone since
	 * 1.5.6.
	 */
	@Test
	void aMethodTheFacadeDoesNotRouteAnswersWithAMethodNotFoundError() {
		HttpResponse<String> response = new A2aClient(this.port)
			.rpc("{\"jsonrpc\":\"2.0\",\"id\":1," + "\"method\":\"not/a/method\",\"params\":{}}");

		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode error = A2aClient.json(response.body()).path("error");
		assertThat(error.path("message").asText()).isEqualTo("Method not found");
		assertThat(error.path("code").asInt()).isEqualTo(-32601);
	}

	/**
	 * The extended card (§3.1.11, §9.4.6) is a non-goal: the card says
	 * {@code supportsAuthenticatedExtendedCard: false}, and the method behind it answers
	 * with the not-configured error rather than a card.
	 */
	@Test
	void theExtendedAgentCardMethodAnswersWithANotConfiguredError() {
		HttpResponse<String> response = new A2aClient(this.port)
			.rpc("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"agent/getAuthenticatedExtendedCard\",\"params\":{}}");

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("-32007").contains("Authenticated Extended Card not configured");
	}

	/**
	 * Subscribe to task (§3.1.6, {@code tasks/resubscribe}) is a non-goal: the run is
	 * synchronous and its record is written when it finishes, so there is nothing to
	 * resubscribe to — the facade refuses the method over the wire.
	 */
	@Test
	void taskResubscriptionIsRefusedOverTheWire() {
		HttpResponse<String> response = new A2aClient(this.port)
			.rpc("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tasks/resubscribe\",\"params\":{\"id\":\"no-run\"}}");

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("-32603")
			.contains("Only message/stream is streamed, not tasks/resubscribe");
	}

	/**
	 * Card signing (§8.4) is a non-goal: the served card declares no security schemes and
	 * no requirements, which is what the absence of signing looks like on the wire.
	 */
	@Test
	void theCardDeclaresNoSecuritySchemes() {
		HttpResponse<String> response = new A2aClient(this.port).get("/a2a/.well-known/agent.json");

		JsonNode card = A2aClient.json(response.body());
		// The positive control on the two assertions below: this is the card with its
		// skills on it, so an empty securitySchemes means the card omits them rather than
		// the request never landed.
		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(card.path("protocolVersion").asText()).isEqualTo("0.3.0");
		assertThat(card.path("skills")).isNotEmpty();
		assertThat(card.path("securitySchemes")).isEmpty();
		assertThat(card.path("security")).isEmpty();
	}

	private static Path createTempDir(String prefix) {
		try {
			return Files.createTempDirectory(prefix);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
