/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.remote;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * The remote-action sidecar: a standalone HTTP server exposing a deterministic action.
 *
 * @author Ivan Rodriguez
 */
public class RemoteActionSidecar {

	/** The type name the sidecar's action consumes. */
	public static final String USER_INPUT = "com.embabel.agent.domain.io.UserInput";

	/** The type name the sidecar's action produces. */
	public static final String BACKGROUND_MESSAGE = "com.embabel.agent.spec.model.BackgroundMessage";

	/** The name of the sidecar's single exposed action. */
	public static final String ACTION_NAME = "remoteDigest";

	/** The JSON mapper used to parse requests and serialize responses. */
	private final ObjectMapper mapper = new ObjectMapper();

	/** The running HTTP server, or null when the sidecar is stopped. */
	private HttpServer server;

	/** The port the server is bound to (set on start). */
	private int port;

	/**
	 * The action catalog: one deterministic action consuming {@code UserInput}, producing
	 * {@code BackgroundMessage}.
	 * @return the action catalog JSON
	 */
	public String actionsJson() {
		return """
				[
				  {
				    "name": "remoteDigest",
				    "description": "Digest the input text on the sidecar (deterministic word/char stats, no LLM)",
				    "inputs":  [{"name": "userInput", "type": "com.embabel.agent.domain.io.UserInput"}],
				    "outputs": [{"name": "it",        "type": "com.embabel.agent.spec.model.BackgroundMessage"}],
				    "pre":   [],
				    "post":  [],
				    "cost": 1.0,
				    "value": 1.0,
				    "can_rerun": true
				  }
				]
				""";
	}

	/**
	 * Starts the sidecar on {@code port} (0 = ephemeral; the bound port is then available
	 * via {@link #port()}).
	 * @param requestedPort the port to bind, or 0 for an ephemeral one
	 */
	public synchronized void start(int requestedPort) throws IOException {
		this.server = HttpServer.create(new InetSocketAddress(requestedPort), 0);
		this.server.createContext("/", this::route);
		this.server.start();
		this.port = this.server.getAddress().getPort();
	}

	public synchronized void stop() {
		if (this.server != null) {
			this.server.stop(0);
		}
	}

	public int port() {
		return this.port;
	}

	public String baseUrl() {
		return "http://localhost:" + this.port;
	}

	private void route(HttpExchange exchange) throws IOException {
		String path = exchange.getRequestURI().getPath();
		String method = exchange.getRequestMethod();
		try {
			if (method.equals("GET") && path.equals("/api/v1/actions")) {
				respond(exchange, 200, actionsJson());
			}
			else if (method.equals("GET") && path.equals("/api/v1/types")) {
				respond(exchange, 200, "[]");
			}
			else if (method.equals("POST") && path.equals("/api/v1/actions/execute")) {
				respond(exchange, 200, execute(exchange));
			}
			else {
				respond(exchange, 404, "{\"error\":\"unknown endpoint \" + \"" + path + "\"}");
			}
		}
		catch (Exception ex) {
			respond(exchange, 500, "{\"error\":\"" + ex.getMessage() + "\"}");
		}
		finally {
			exchange.close();
		}
	}

	/**
	 * Runs the action: reads the input text from {@code parameters.input.content} and
	 * digests it.
	 * @param exchange the HTTP exchange carrying the execution request
	 * @return the action output as a JSON string
	 */
	private String execute(HttpExchange exchange) throws IOException {
		String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		JsonNode req = this.mapper.readTree(body);
		String name = req.path("action_name").asText("");
		if (!ACTION_NAME.equals(name)) {
			throw new IllegalArgumentException("unknown action: " + name);
		}
		JsonNode params = req.path("parameters");
		JsonNode input = params.path("userInput");
		String content = input.path("content").asText("");
		if (content.isBlank() && !input.isMissingNode()) {
			// Fall back to a bare-string input if the value was not nested under
			// `content`.
			content = input.isTextual() ? input.asText() : input.toString();
		}

		int words = content.isBlank() ? 0 : content.trim().split("\\s+").length;
		int chars = content.length();
		String digest = "Digested on the remote sidecar (no LLM): " + words + " words, " + chars
				+ " chars. Input began: \"" + firstWord(content) + "\"";

		// The output is a BackgroundMessage-shaped object (content + timestamp).
		return this.mapper.writeValueAsString(Map.of("content", digest, "timestamp", Instant.now().toString()));
	}

	private String firstWord(String s) {
		String t = s.trim();
		return t.isEmpty() ? "" : t.split("\\s+")[0];
	}

	private void respond(HttpExchange exchange, int status, String json) throws IOException {
		byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json");
		exchange.sendResponseHeaders(status, bytes.length);
		try (OutputStream os = exchange.getResponseBody()) {
			os.write(bytes);
		}
	}

}
