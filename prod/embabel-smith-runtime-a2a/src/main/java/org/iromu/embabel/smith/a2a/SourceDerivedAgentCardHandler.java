/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import java.util.List;

import com.embabel.agent.a2a.server.A2ARequestHandler;
import com.embabel.agent.a2a.server.AgentCardHandler;
import com.embabel.agent.core.AgentPlatform;
import io.a2a.spec.AgentCapabilities;
import io.a2a.spec.AgentCard;
import io.a2a.spec.AgentProvider;
import io.a2a.spec.JSONRPCResponse;
import io.a2a.spec.NonStreamingJSONRPCRequest;
import io.a2a.spec.StreamingJSONRPCRequest;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

// Streaming delegation is not redundant: the interface's default throws, so omitting it would break message/stream.
public class SourceDerivedAgentCardHandler implements AgentCardHandler {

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

	private final SpecSourceSkills skills;

	public SourceDerivedAgentCardHandler(String path, AgentPlatform agentPlatform, A2ARequestHandler requestHandler,
			SpecSourceSkills skills) {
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
				.extensions(List.of())
				.build())
			.defaultInputModes(DEFAULT_MODES)
			.defaultOutputModes(DEFAULT_MODES)
			.skills(this.skills.skills())
			.supportsAuthenticatedExtendedCard(false)
			.protocolVersion(PROTOCOL_VERSION)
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
