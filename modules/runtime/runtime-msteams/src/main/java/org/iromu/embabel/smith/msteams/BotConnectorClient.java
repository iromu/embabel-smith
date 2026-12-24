/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

// The Bot Framework connector's send-to-conversation API, as the connector
// authentication contract names it: the bot proves its identity with a service-to-
// service token from the botframework.com tenant — client credentials, the
// https://api.botframework.com/.default scope — cached until near its expiry, and
// carries it as a Bearer token on every call. The token endpoint is a constructor
// argument so the tests stand their own in its place; production passes
// {@link #TOKEN_URL}.
class BotConnectorClient {

	static final String TOKEN_URL = "https://login.microsoftonline.com/botframework.com/oauth2/v2.0/token";

	private static final String TOKEN_SCOPE = "https://api.botframework.com/.default";

	// The contract's token lives an hour; refreshing a minute early keeps a send from
	// ever carrying one that expires in flight.
	private static final Duration REFRESH_MARGIN = Duration.ofSeconds(60);

	private static final Logger log = LoggerFactory.getLogger(BotConnectorClient.class);

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private final String appId;

	private final String appSecret;

	private final String tokenUrl;

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	private final AtomicReference<CachedToken> token = new AtomicReference<>();

	BotConnectorClient(String appId, String appSecret, String tokenUrl) {
		this.appId = appId;
		this.appSecret = appSecret;
		this.tokenUrl = tokenUrl;
	}

	// Posts the activity to the conversation the incoming activity named, on the
	// serviceUrl the channel gave it. A non-2xx answer is the channel refusing the
	// send, and the run's reply is lost — the failure is logged, never retried: a
	// duplicate send is worse than a missed one.
	void sendToConversation(String serviceUrl, String conversationId, String activityId, ObjectNode activity) {
		var url = serviceUrl + "/v3/conversations/" + conversationId + "/activities/" + activityId;
		var request = HttpRequest.newBuilder(URI.create(url))
			.timeout(Duration.ofSeconds(30))
			.header("Authorization", "Bearer " + accessToken())
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(activity.toString()))
			.build();
		try {
			var response = this.http.send(request, HttpResponse.BodyHandlers.ofString());
			if ((response.statusCode() < 200) || (response.statusCode() >= 300)) {
				log.warn("the connector refused the send to {}: HTTP {}", url, response.statusCode());
				throw new IllegalStateException("the connector answered " + response.statusCode() + " for " + url);
			}
		}
		catch (java.io.IOException ex) {
			throw new IllegalStateException("the connector send to " + url + " failed", ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("the connector send to " + url + " was interrupted", ex);
		}
	}

	private String accessToken() {
		var cached = this.token.get();
		if ((cached != null) && cached.expiresAt().isAfter(Instant.now().plus(REFRESH_MARGIN))) {
			return cached.value();
		}
		var form = "grant_type=client_credentials" + "&client_id=" + encode(this.appId) + "&client_secret="
				+ encode(this.appSecret) + "&scope=" + encode(TOKEN_SCOPE);
		var request = HttpRequest.newBuilder(URI.create(this.tokenUrl))
			.timeout(Duration.ofSeconds(10))
			.header("Content-Type", "application/x-www-form-urlencoded")
			.POST(HttpRequest.BodyPublishers.ofString(form))
			.build();
		try {
			var response = this.http.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() != 200) {
				throw new IllegalStateException("the token endpoint answered " + response.statusCode()
						+ " — check the bot's App ID and secret");
			}
			var body = MAPPER.readTree(response.body());
			var value = body.path("access_token").asText(null);
			var expiresIn = body.path("expires_in").asLong(0);
			if (value == null) {
				throw new IllegalStateException("the token endpoint's answer carries no access_token");
			}
			this.token.set(new CachedToken(value, Instant.now().plusSeconds(expiresIn)));
			return value;
		}
		catch (java.io.IOException ex) {
			throw new IllegalStateException("the connector token request failed", ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("the connector token request was interrupted", ex);
		}
	}

	private static String encode(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	private record CachedToken(String value, Instant expiresAt) {
	}

}
