/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.modelcontextprotocol.client.McpSyncClient;
import org.iromu.embabel.smith.runtime.TestPacks;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.ai.mcp.client.common.autoconfigure.NamedClientMcpTransport;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

// Pins what a plain boot connects: a pack's mcp.json servers ride the same transport
// channel the starter's own auto-configurations feed, and the client pipeline builds
// clients from them. The fixture server cannot answer an initialize, so the boot leaves
// initialization off: what the journey pins is the wiring, not liveness.
@SpringBootTest(properties = { "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=test",
		"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
		"spring.ai.mcp.client.initialized=false" })
@DisplayName("with a pack declaring MCP servers")
class DeclaredMcpServersIT {

	@DynamicPropertySource
	static void declaringSource(DynamicPropertyRegistry registry) throws IOException {
		Path library = Files.createTempDirectory("declared-mcp");
		TestPacks.library(library, "mcp-declaring");
		registry.add("embabel-smith.source", () -> "folder:" + library);
	}

	@Autowired
	private ObjectProvider<List<NamedClientMcpTransport>> transports;

	@Autowired
	private ObjectProvider<List<McpSyncClient>> clients;

	@Test
	void theDeclaredServerReachesTheTransportChannel() {
		List<String> names = this.transports.stream().flatMap(List::stream).map(NamedClientMcpTransport::name).toList();
		assertThat(names).contains("declared-stdio");
	}

	@Test
	void theDeclaredServerIsBuiltIntoAClient() {
		List<String> clientNames = this.clients.stream()
			.flatMap(List::stream)
			.map((client) -> client.getClientInfo().name())
			.toList();
		assertThat(clientNames).anyMatch((name) -> name.contains("declared-stdio"));
	}

}
