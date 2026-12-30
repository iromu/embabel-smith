/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;

import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.client.transport.StdioClientTransport;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.ai.mcp.client.common.autoconfigure.NamedClientMcpTransport;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSpecMcpServersAutoConfigurationTest {

	@TempDir
	Path spec;

	@Test
	void aSpecWithoutTheFileDeclaresNothing() {
		assertThat(AgentSpecMcpServersAutoConfiguration.declared(spec(), expander())).isEmpty();
	}

	@Test
	void aStdioServerBecomesASpawnTransport() throws IOException {
		writeMcpJson("""
				{
				  "mcpServers": {
				    "search-web": { "type": "stdio", "command": "npx", "args": ["-y", "server"] }
				  }
				}
				""");

		List<NamedClientMcpTransport> transports = AgentSpecMcpServersAutoConfiguration.declared(spec(), expander());

		assertThat(transports).hasSize(1);
		assertThat(transports.get(0).name()).isEqualTo("search-web");
		assertThat(transports.get(0).transport()).isInstanceOf(StdioClientTransport.class);
	}

	@Test
	void anHttpServerBecomesAConnectTransport() throws IOException {
		writeMcpJson("""
				{
				  "mcpServers": {
				    "remote": {
				      "type": "http",
				      "url": "https://mcp.example.com/mcp",
				      "headers": { "Authorization": "Bearer token" }
				    }
				  }
				}
				""");

		List<NamedClientMcpTransport> transports = AgentSpecMcpServersAutoConfiguration.declared(spec(), expander());

		assertThat(transports).hasSize(1);
		assertThat(transports.get(0).name()).isEqualTo("remote");
		assertThat(transports.get(0).transport()).isInstanceOf(HttpClientStreamableHttpTransport.class);
	}

	@Test
	void declarationsKeepTheirOrder() throws IOException {
		writeMcpJson("""
				{
				  "mcpServers": {
				    "first": { "type": "stdio", "command": "npx" },
				    "second": { "type": "http", "url": "https://mcp.example.com/mcp" }
				  }
				}
				""");

		assertThat(AgentSpecMcpServersAutoConfiguration.declared(spec(), expander()))
			.extracting(NamedClientMcpTransport::name)
			.containsExactly("first", "second");
	}

	@Test
	void aDisabledServerIsLeftAlone() throws IOException {
		writeMcpJson("""
				{
				  "mcpServers": {
				    "search-web": { "type": "stdio", "command": "npx", "enabled": false }
				  }
				}
				""");

		assertThat(AgentSpecMcpServersAutoConfiguration.declared(spec(), expander())).isEmpty();
	}

	@Test
	void aFileThatCannotBeReadDeclaresNothing() throws IOException {
		Files.writeString(spec.resolve("mcp.json"), "{ broken ");

		assertThat(AgentSpecMcpServersAutoConfiguration.declared(spec(), expander())).isEmpty();
	}

	@Test
	void aServerTheTransportsCannotBeBuiltFromIsLeftAlone() throws IOException {
		// A URL the SDK cannot parse leaves the server absent rather than failing the
		// boot, as an unresolvable source does.
		writeMcpJson("""
				{
				  "mcpServers": {
				    "broken": { "type": "http", "url": "not a url" }
				  }
				}
				""");

		assertThat(AgentSpecMcpServersAutoConfiguration.declared(spec(), expander())).isEmpty();
	}

	@Test
	void anUnsetReferenceTakesItsDefaultBeforeConnecting() throws IOException {
		// An unexpanded ${...} is not a parseable URL, so a transport built at all
		// proves the reference resolved to its default before the transport was built.
		writeMcpJson("""
				{
				  "mcpServers": {
				    "remote": {
				      "type": "http",
				      "url": "${MCP_WIRING_BASE_URL:-https://mcp.example.com/mcp}",
				      "headers": { "Authorization": "Bearer ${MCP_WIRING_TOKEN:-tok}" }
				    }
				  }
				}
				""");

		List<NamedClientMcpTransport> transports = AgentSpecMcpServersAutoConfiguration.declared(spec(), expander());

		assertThat(transports).hasSize(1);
		assertThat(transports.get(0).transport()).isInstanceOf(HttpClientStreamableHttpTransport.class);
	}

	@Test
	void aSetReferenceResolvesFromTheEnvironmentBeforeConnecting() throws IOException {
		// The variable resolves to a URL the SDK cannot parse, so the server is left
		// absent — the environment's value won over the declaration's default.
		writeMcpJson("""
				{
				  "mcpServers": {
				    "remote": {
				      "type": "http",
				      "url": "${MCP_WIRING_BASE_URL:-https://mcp.example.com/mcp}"
				    }
				  }
				}
				""");

		assertThat(AgentSpecMcpServersAutoConfiguration.declared(spec(), expander("MCP_WIRING_BASE_URL", "not a url")))
			.isEmpty();
	}

	private McpDeclarationExpander expander(String... nameValuePairs) {
		var values = new LinkedHashMap<String, Object>();
		for (var i = 0; i < nameValuePairs.length; i += 2) {
			values.put(nameValuePairs[i], nameValuePairs[i + 1]);
		}
		var environment = new StandardEnvironment();
		environment.getPropertySources().addFirst(new MapPropertySource("test", values));
		return new McpDeclarationExpander(environment);
	}

	private void writeMcpJson(String content) throws IOException {
		Files.writeString(spec.resolve("mcp.json"), content);
	}

	private ResolvedSpec spec() {
		return new ResolvedSpec(this.spec, "declaring-spec", "hash", true);
	}

}
