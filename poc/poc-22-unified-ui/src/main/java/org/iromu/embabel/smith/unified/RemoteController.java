/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.unified;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.iromu.embabel.smith.unified.dto.RemoteRequest;
import org.iromu.embabel.smith.unified.dto.RemoteResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The Remote pane (POC 22): invoke a remote action over the network.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class RemoteController {

	private static final String ACTION_NAME = "remoteDigest";

	private final String sidecarUrl;

	private final String mcpUrl;

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

	private final ObjectMapper mapper = new ObjectMapper();

	public RemoteController(@Value("${builder.remote-sidecar-url:http://localhost:18090}") String sidecarUrl,
			@Value("${builder.remote-mcp-url:http://localhost:8080}") String mcpUrl) {
		this.sidecarUrl = sidecarUrl;
		this.mcpUrl = mcpUrl;
	}

	/**
	 * Invoke the remote action on the sidecar; a "not running" body when the sidecar is
	 * down.
	 * @param request the remote request (user input for the action).
	 * @return the remote response (action content, or a "not running" body).
	 */
	@PostMapping("/api/remote")
	public RemoteResponse remote(@RequestBody RemoteRequest request) {
		String body = String.format("{\"action_name\":\"%s\",\"parameters\":{\"userInput\":{\"content\":\"%s\"}}}",
				ACTION_NAME, escape(request.inputOrDefault()));
		HttpRequest httpRequest = HttpRequest.newBuilder()
			.uri(URI.create(this.sidecarUrl + "/api/v1/actions/execute"))
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(body))
			.timeout(Duration.ofSeconds(10))
			.build();
		try {
			HttpResponse<String> response = this.http.send(httpRequest, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() != 200) {
				return RemoteResponse.notRunning(
						"backing process not running (sidecar returned HTTP " + response.statusCode() + ")",
						this.mcpUrl);
			}
			JsonNode node = this.mapper.readTree(response.body());
			String content = node.path("content").asText("");
			return RemoteResponse.ok(ACTION_NAME, content, this.mcpUrl);
		}
		catch (Exception ex) {
			return RemoteResponse.notRunning(
					"backing process not running: " + ((ex.getMessage() == null) ? ex.toString() : ex.getMessage()),
					this.mcpUrl);
		}
	}

	private static String escape(String s) {
		return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r");
	}

}
