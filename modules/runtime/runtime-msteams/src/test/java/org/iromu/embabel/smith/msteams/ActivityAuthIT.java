/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.junit.jupiter.api.Test;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The auth switch on the served endpoint: with it on, an activity that carries no token
 * the Bot Framework signed is refused with the 403 the connector contract names, and
 * never reaches the engine. That the refusal happens at all proves the validator is wired
 * into the request path — with the switch off the same request is answered, which
 * MessagesControllerIT proves beside it. The token's own verification is the validator's
 * unit, stood against an in-process JWKS document there.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_API_KEY=test",
				"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
				"embabel-smith.msteams.auth-enabled=true", "embabel-smith.msteams.app-id=it-app-id",
				"embabel-smith.source=folder:../../../agent-specs" })
class ActivityAuthIT {

	@LocalServerPort
	private int port;

	@Test
	void refusesAnActivityWithoutAToken() throws Exception {
		var response = post(null, MESSAGE_ACTIVITY);

		assertThat(response.statusCode()).isEqualTo(403);
	}

	@Test
	void refusesAnActivityWhoseTokenIsGarbage() throws Exception {
		var response = post("Bearer not-a-jwt", MESSAGE_ACTIVITY);

		assertThat(response.statusCode()).isEqualTo(403);
	}

	private HttpResponse<String> post(String authorization, String activity) throws Exception {
		var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + "/api/messages"))
			.timeout(Duration.ofSeconds(30))
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(activity));
		if (authorization != null) {
			builder.header("Authorization", authorization);
		}
		return HttpClient.newHttpClient().send(builder.build(), HttpResponse.BodyHandlers.ofString());
	}

	private static final String MESSAGE_ACTIVITY = """
			{
			  "type": "message",
			  "id": "act-auth-1",
			  "channelId": "msteams",
			  "from": {"id": "user-it", "name": "Alex"},
			  "recipient": {"id": "bot-it", "name": "Smith"},
			  "conversation": {"id": "convo-it", "conversationType": "personal"},
			  "text": "what is 2+2"
			}""";

}
