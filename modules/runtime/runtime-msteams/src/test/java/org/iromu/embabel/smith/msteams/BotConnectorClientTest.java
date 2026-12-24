/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// The connector contract, exercised offline: the token endpoint and the send endpoint
// stand in on an in-process server, and what the client puts on the wire — the client
// credentials form, the Bearer header, the activity JSON — is read back off the server.
// Each test takes a fresh client, so the token cache is the cache under test and never
// a leftover of the test before it.
class BotConnectorClientTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static HttpServer server;

	private static final AtomicInteger tokenRequests = new AtomicInteger();

	private static final AtomicReference<String> lastTokenForm = new AtomicReference<>();

	private static final AtomicReference<String> lastSendAuth = new AtomicReference<>();

	private static final AtomicReference<String> lastSendBody = new AtomicReference<>();

	private static volatile int tokenStatus = 200;

	private static volatile int sendStatus = 201;

	private BotConnectorClient client;

	@BeforeAll
	static void setUp() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/token", exchange -> {
			tokenRequests.incrementAndGet();
			lastTokenForm.set(new String(exchange.getRequestBody().readAllBytes()));
			if (tokenStatus != 200) {
				respond(exchange, tokenStatus, "{}");
				return;
			}
			respond(exchange, 200, """
					{"token_type":"Bearer","expires_in":3600,"access_token":"tok-1"}""");
		});
		server.createContext("/v3", exchange -> {
			lastSendAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
			lastSendBody.set(new String(exchange.getRequestBody().readAllBytes()));
			respond(exchange, sendStatus, "{}");
		});
		server.start();
	}

	@AfterAll
	static void tearDown() {
		if (server != null) {
			server.stop(0);
		}
	}

	@BeforeEach
	void freshClientAndRecordings() {
		tokenRequests.set(0);
		lastTokenForm.set(null);
		lastSendAuth.set(null);
		lastSendBody.set(null);
		this.client = new BotConnectorClient("app-id", "app-secret",
				"http://127.0.0.1:" + server.getAddress().getPort() + "/token");
	}

	@Nested
	class ForASendTheClientMakes {

		@Test
		void requestsTheServiceTokenWithTheContractsForm() {
			client.sendToConversation(baseUrl(), "convo-1", "act-1", activity());

			var form = lastTokenForm.get();
			assertThat(form).contains("grant_type=client_credentials")
				.contains("client_id=app-id")
				.contains("client_secret=app-secret")
				.contains("scope=https%3A%2F%2Fapi.botframework.com%2F.default");
		}

		@Test
		void carriesTheServiceTokenAsABearerAndTheActivityAsTheBody() {
			client.sendToConversation(baseUrl(), "convo-1", "act-1", activity());

			assertThat(lastSendAuth.get()).isEqualTo("Bearer tok-1");
			assertThat(lastSendBody.get()).isEqualTo(activity().toString());
		}

		@Test
		void cachesTheTokenBetweenSends() {
			client.sendToConversation(baseUrl(), "convo-1", "act-1", activity());
			client.sendToConversation(baseUrl(), "convo-1", "act-2", activity());

			assertThat(tokenRequests.get()).isEqualTo(1);
		}

	}

	@Nested
	class ForARefusalTheContractNames {

		@Test
		void failsLoudlyWhenTheTokenEndpointRefuses() {
			tokenStatus = 400;
			try {
				assertThatThrownBy(() -> client.sendToConversation(baseUrl(), "convo-1", "act-1", activity()))
					.isInstanceOf(IllegalStateException.class)
					.hasMessageContaining("400");
			}
			finally {
				tokenStatus = 200;
			}
		}

		@Test
		void failsLoudlyWhenTheConnectorRefusesTheSend() {
			sendStatus = 500;
			try {
				assertThatThrownBy(() -> client.sendToConversation(baseUrl(), "convo-1", "act-1", activity()))
					.isInstanceOf(IllegalStateException.class)
					.hasMessageContaining("500");
			}
			finally {
				sendStatus = 201;
			}
		}

	}

	private static String baseUrl() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	private static ObjectNode activity() {
		var activity = MAPPER.createObjectNode();
		activity.put("type", "message");
		activity.put("text", "the reply");
		return activity;
	}

	private static void respond(HttpExchange exchange, int status, String body) throws IOException {
		byte[] bytes = body.getBytes();
		exchange.getResponseHeaders().set("Content-Type", "application/json");
		exchange.sendResponseHeaders(status, bytes.length);
		try (OutputStream stream = exchange.getResponseBody()) {
			stream.write(bytes);
		}
	}

}
