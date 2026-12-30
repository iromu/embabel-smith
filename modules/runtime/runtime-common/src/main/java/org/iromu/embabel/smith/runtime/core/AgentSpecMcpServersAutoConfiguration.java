/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.client.transport.ServerParameters;
import io.modelcontextprotocol.client.transport.StdioClientTransport;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.spec.McpClientTransport;
import org.iromu.embabel.smith.specformat.io.Json;
import org.iromu.embabel.smith.specformat.model.AgentSpecMcpServers;
import org.iromu.embabel.smith.specformat.model.McpServerDeclaration;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.ai.mcp.client.common.autoconfigure.NamedClientMcpTransport;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

/**
 * Connects the MCP servers the configured spec sources declare, alongside the clients a
 * boot's properties already wire. The declared servers ride the starter's own
 * {@code List<NamedClientMcpTransport>} channel, so every client the boot builds from
 * them is initialized, closed and consumed exactly like a property-configured one. Where
 * properties already wire a server, the declaration adds a second client rather than
 * displacing it; {@code enabled: false} is left alone.
 *
 * @author Ivan Rodriguez
 */
@AutoConfiguration
@ConditionalOnClass(NamedClientMcpTransport.class)
@EnableConfigurationProperties(EmbabelSmithProperties.class)
public class AgentSpecMcpServersAutoConfiguration {

	private static final Logger log = LoggerFactory.getLogger(AgentSpecMcpServersAutoConfiguration.class);

	/**
	 * The MCP transports the configured sources declare, in declaration order.
	 * @param properties the boot's spec sources
	 * @param environment the boot's environment, resolving the declarations' references
	 * @return the declared transports, for the starter's client pipeline to build from
	 */
	@Bean
	List<NamedClientMcpTransport> specDeclaredMcpTransports(EmbabelSmithProperties properties,
			Environment environment) {
		List<NamedClientMcpTransport> transports = new ArrayList<>();
		var expander = new McpDeclarationExpander(environment);
		for (String uri : properties.sources()) {
			scan(uri, expander, transports);
		}
		return List.copyOf(transports);
	}

	// A source that cannot be resolved at boot is a warning, not a failed boot: the
	// servers it would have declared are absent, and every other connection answers as
	// before.
	private void scan(String uri, McpDeclarationExpander expander, List<NamedClientMcpTransport> into) {
		ResolvedSpecSource source;
		try {
			source = SpecSource.parse(uri).resolve();
		}
		catch (RuntimeException ex) {
			log.warn("Spec source '{}' could not be scanned for MCP servers: {}", uri, ex.getMessage());
			return;
		}
		for (ResolvedSpec spec : source.specs()) {
			declared(spec, expander).forEach(into::add);
		}
	}

	static List<NamedClientMcpTransport> declared(ResolvedSpec spec, McpDeclarationExpander expander) {
		Path file = spec.root().resolve(AgentSpecMcpServers.FILE);
		if (!Files.isRegularFile(file)) {
			return List.of();
		}
		AgentSpecMcpServers declaration;
		try {
			declaration = Json.mapper().readValue(Files.readString(file), AgentSpecMcpServers.class);
		}
		catch (IOException | RuntimeException ex) {
			log.warn("Spec '{}' declares {} which could not be read: {}", spec.name(), AgentSpecMcpServers.FILE,
					ex.getMessage());
			return List.of();
		}
		List<NamedClientMcpTransport> transports = new ArrayList<>();
		declaration.mcpServers().forEach((name, server) -> {
			if (!server.enabled()) {
				log.info("MCP server {} declared by spec '{}' is disabled", name, spec.name());
				return;
			}
			try {
				log.info("Connecting MCP server {} declared by spec '{}'", name, spec.name());
				transports.add(new NamedClientMcpTransport(name, transport(expander.expand(server))));
			}
			catch (RuntimeException ex) {
				// A declaration the transports cannot be built from — a URL the SDK
				// cannot parse, most likely — leaves the server absent rather than
				// failing the boot, as an unresolvable source does.
				log.warn("MCP server '{}' declared by spec '{}' could not be connected: {}", name, spec.name(),
						ex.getMessage());
			}
		});
		return List.copyOf(transports);
	}

	private static McpClientTransport transport(McpServerDeclaration server) {
		var jsonMapper = new JacksonMcpJsonMapper(JsonMapper.shared());
		if ("stdio".equals(server.type())) {
			ServerParameters parameters = ServerParameters.builder(server.command())
				.args(server.args())
				.env(server.env())
				.build();
			return new StdioClientTransport(parameters, jsonMapper);
		}
		var builder = HttpClientStreamableHttpTransport.builder(server.url())
			.clientBuilder(HttpClient.newBuilder())
			.jsonMapper(jsonMapper);
		// The SDK's default endpoint is /mcp, which replaces the base URL's path; a
		// declared URL carrying its own path is honoured by passing that path on.
		String path = URI.create(server.url()).getPath();
		if ((path != null) && !path.isBlank() && !"/".equals(path)) {
			builder.endpoint(path);
		}
		if (!server.headers().isEmpty()) {
			builder.addHttpRequestCustomizer(
					(request, method, endpoint, body, context) -> server.headers().forEach(request::header));
		}
		return builder.build();
	}

}
