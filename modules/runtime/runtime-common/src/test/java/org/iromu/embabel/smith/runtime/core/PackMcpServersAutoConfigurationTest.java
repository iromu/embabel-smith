/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.client.transport.StdioClientTransport;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.ai.mcp.client.common.autoconfigure.NamedClientMcpTransport;

import static org.assertj.core.api.Assertions.assertThat;

class PackMcpServersAutoConfigurationTest {

	@TempDir
	Path pack;

	@Test
	void aPackWithoutTheFileDeclaresNothing() {
		assertThat(PackMcpServersAutoConfiguration.declared(spec())).isEmpty();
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

		List<NamedClientMcpTransport> transports = PackMcpServersAutoConfiguration.declared(spec());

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

		List<NamedClientMcpTransport> transports = PackMcpServersAutoConfiguration.declared(spec());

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

		assertThat(PackMcpServersAutoConfiguration.declared(spec())).extracting(NamedClientMcpTransport::name)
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

		assertThat(PackMcpServersAutoConfiguration.declared(spec())).isEmpty();
	}

	@Test
	void aFileThatCannotBeReadDeclaresNothing() throws IOException {
		Files.writeString(pack.resolve("mcp.json"), "{ broken ");

		assertThat(PackMcpServersAutoConfiguration.declared(spec())).isEmpty();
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

		assertThat(PackMcpServersAutoConfiguration.declared(spec())).isEmpty();
	}

	private void writeMcpJson(String content) throws IOException {
		Files.writeString(pack.resolve("mcp.json"), content);
	}

	private ResolvedSpec spec() {
		return new ResolvedSpec(this.pack, "declaring-pack", "hash", true);
	}

}
