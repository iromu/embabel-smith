/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.util.List;
import java.util.Map;

import com.embabel.agent.a2a.server.A2ARequestHandler;
import com.embabel.agent.a2a.server.AgentCardHandler;
import com.embabel.agent.core.AgentPlatform;
import io.a2a.spec.AgentCapabilities;
import io.a2a.spec.AgentCard;
import io.a2a.spec.AgentExtension;
import io.a2a.spec.AgentProvider;
import io.a2a.spec.JSONRPCResponse;
import io.a2a.spec.NonStreamingJSONRPCRequest;
import io.a2a.spec.StreamingJSONRPCRequest;
import org.iromu.embabel.smith.runtime.a2ui.A2uiEmitter;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

// The surface's card: one skill per goal the source exports, and the A2UI extension
// advertised — the URI a renderer activates and the catalog the emitter composes.
public class A2uiAgentCardHandler implements AgentCardHandler {

	/** The path the endpoint is served under: {@code /a2a}. */
	public static final String ENDPOINT_PATH = "a2a";

	/** The A2UI extension URI; it encodes the protocol version it carries. */
	public static final String A2UI_EXTENSION_URI = "https://a2ui.org/a2a-extension/a2ui/v1.0";

	/** The library's card version — a constant there, so a constant here. */
	private static final String CARD_VERSION = "0.1.0-SNAPSHOT";

	/** The library's provider, verbatim. */
	private static final AgentProvider PROVIDER = new AgentProvider("Embabel", "https://embabel.com");

	/** The library's documentation link, verbatim. */
	private static final String DOCUMENTATION_URL = "https://embabel.com/docs";

	/** The library's default content modes, verbatim. */
	private static final List<String> DEFAULT_MODES = List.of("application/json", "text/plain");

	/** The protocol this endpoint speaks, and the field a client reads to learn it. */
	private static final String PROTOCOL_VERSION = "0.3.0";

	private final String path;

	private final AgentPlatform agentPlatform;

	private final A2ARequestHandler requestHandler;

	private final A2uiSourceSkills skills;

	public A2uiAgentCardHandler(String path, AgentPlatform agentPlatform, A2ARequestHandler requestHandler,
			A2uiSourceSkills skills) {
		this.path = path;
		this.agentPlatform = agentPlatform;
		this.requestHandler = requestHandler;
		this.skills = skills;
	}

	@Override
	public String getPath() {
		return this.path;
	}

	@Override
	public AgentCard agentCard(String scheme, String host, int port) {
		return new AgentCard.Builder().name(this.agentPlatform.getName())
			.description(this.agentPlatform.getDescription())
			.url(scheme + "://" + host + ":" + port + "/" + this.path)
			.provider(PROVIDER)
			.version(CARD_VERSION)
			.documentationUrl(DOCUMENTATION_URL)
			.capabilities(new AgentCapabilities.Builder().streaming(true)
				.pushNotifications(false)
				.stateTransitionHistory(false)
				.extensions(List.of(a2uiExtension()))
				.build())
			.defaultInputModes(DEFAULT_MODES)
			.defaultOutputModes(DEFAULT_MODES)
			.skills(this.skills.skills())
			.supportsAuthenticatedExtendedCard(false)
			.protocolVersion(PROTOCOL_VERSION)
			.build();
	}

	// The extension's params name the catalog the emitter composes; acceptsInlineCatalogs
	// stays at its false default and is not stated.
	private static AgentExtension a2uiExtension() {
		return new AgentExtension.Builder().uri(A2UI_EXTENSION_URI)
			.description("Provides agent driven UI using the A2UI JSON format.")
			.required(false)
			.params(Map.of("supportedCatalogIds", List.of(A2uiEmitter.CATALOG_ID)))
			.build();
	}

	@Override
	public JSONRPCResponse<?> handleJsonRpc(NonStreamingJSONRPCRequest<?> request) {
		return this.requestHandler.handleJsonRpc(request);
	}

	@Override
	public SseEmitter handleJsonRpcStream(StreamingJSONRPCRequest<?> request) {
		return this.requestHandler.handleJsonRpcStream(request);
	}

	@Override
	public String infoString(Boolean verbose, int indent) {
		return "\t".repeat(indent) + getClass().getSimpleName() + "[path=" + this.path + ", platform="
				+ this.agentPlatform.getName() + "]";
	}

}
