/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.validation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSpecMcpJsonTest {

	private final AgentSpecValidator validator = new AgentSpecValidator();

	// --- a correctly declared server stays clean ------------------------------

	@Test
	void acceptsADeclaredServerOfBothTransports(@TempDir Path dir) throws Exception {
		writePack(dir);
		mcpJson(dir, """
				{
				  "mcpServers": {
				    "search-web": {
				      "type": "stdio",
				      "command": "npx",
				      "args": ["-y", "@modelcontextprotocol/server-search"],
				      "env": { "SEARCH_TOKEN": "tok" },
				      "enabled": true
				    },
				    "remote-server": {
				      "type": "http",
				      "url": "https://mcp.example.com/mcp",
				      "headers": { "Authorization": "Bearer token" }
				    }
				  }
				}
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(apartFromRewriteNote(result)).isEmpty();
		assertThat(result.isValid()).isTrue();
	}

	@Test
	void acceptsAnMcpFileCarryingNothing(@TempDir Path dir) throws Exception {
		writePack(dir);
		mcpJson(dir, "{ \"mcpServers\": {} }");

		assertThat(apartFromRewriteNote(validator.validate(dir))).isEmpty();
		assertThat(validator.validate(dir).isValid()).isTrue();
	}

	// --- keys the format does not implement ----------------------------------

	@Test
	void refusesAnUnknownTopLevelKey(@TempDir Path dir) throws Exception {
		writePack(dir);
		mcpJson(dir, """
				{
				  "mcpServers": {
				    "search-web": { "type": "stdio", "command": "npx" }
				  },
				  "mcpServer": {}
				}
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("MCP_SERVERS_UNKNOWN_KEY");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("key 'mcpServer'").contains("mcpServers");
	}

	@Test
	void refusesACwdKeyTheRuntimeHasNoKnobFor(@TempDir Path dir) throws Exception {
		// The community proposal carries cwd; the runtime's stdio transport takes
		// command,
		// args and env and has no working-directory knob, so the key reads as a control
		// that was configured while doing nothing — the one failure mode the format's
		// invariants exist to prevent.
		writePack(dir);
		mcpJson(dir, """
				{
				  "mcpServers": {
				    "search-web": { "type": "stdio", "command": "npx", "cwd": "/srv" }
				  }
				}
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("MCP_SERVERS_UNKNOWN_KEY");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("cwd").contains("search-web");
	}

	// --- a transport the format does not connect ------------------------------

	@Test
	void refusesAServerWithAnUnknownType(@TempDir Path dir) throws Exception {
		writePack(dir);
		mcpJson(dir, """
				{
				  "mcpServers": {
				    "search-web": { "type": "sse", "url": "https://mcp.example.com/sse" }
				  }
				}
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("MCP_SERVERS_UNKNOWN_TYPE");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("sse").contains("search-web");
	}

	@Test
	void refusesAServerWithNoType(@TempDir Path dir) throws Exception {
		writePack(dir);
		mcpJson(dir, """
				{
				  "mcpServers": {
				    "search-web": { "command": "npx" }
				  }
				}
				""");

		assertThat(validator.validate(dir).issuesWithCode("MCP_SERVERS_UNKNOWN_TYPE")).hasSize(1);
	}

	// --- a server that would connect to nothing -------------------------------

	@Test
	void refusesAStdioServerWithNoCommand(@TempDir Path dir) throws Exception {
		writePack(dir);
		mcpJson(dir, """
				{
				  "mcpServers": {
				    "search-web": { "type": "stdio", "args": ["-y", "server"] }
				  }
				}
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("MCP_SERVERS_NO_COMMAND");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("search-web").contains("command").contains("nothing to run");
	}

	@Test
	void refusesAnHttpServerWithNoUrl(@TempDir Path dir) throws Exception {
		writePack(dir);
		mcpJson(dir, """
				{
				  "mcpServers": {
				    "remote-server": { "type": "http", "headers": { "Authorization": "Bearer token" } }
				  }
				}
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("MCP_SERVERS_NO_URL");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("remote-server").contains("url").contains("nothing to connect to");
	}

	@Test
	void refusesAKeyOnTheWrongTransport(@TempDir Path dir) throws Exception {
		// url belongs to an http server and command to a stdio one; on the wrong
		// transport
		// both read as configured while doing nothing.
		writePack(dir);
		mcpJson(dir, """
				{
				  "mcpServers": {
				    "search-web": { "type": "stdio", "command": "npx", "url": "https://mcp.example.com/mcp" },
				    "remote-server": { "type": "http", "url": "https://mcp.example.com/mcp", "command": "npx" }
				  }
				}
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("MCP_SERVERS_MALFORMED");
		assertThat(issues).hasSize(2);
		assertThat(issues.get(0).message()).contains("search-web").contains("url").contains("stdio");
		assertThat(issues.get(1).message()).contains("remote-server").contains("command").contains("http");
	}

	// --- shapes the runtime cannot build transports from ----------------------

	@Test
	void refusesMalformedValues(@TempDir Path dir) throws Exception {
		writePack(dir);
		mcpJson(dir, """
				{
				  "mcpServers": {
				    "search-web": {
				      "type": "stdio",
				      "command": "npx",
				      "args": "-y",
				      "env": { "SEARCH_TOKEN": 7 },
				      "enabled": "true"
				    },
				    "remote-server": {
				      "type": "http",
				      "url": "https://mcp.example.com/mcp",
				      "headers": { "Authorization": 7 }
				    }
				  }
				}
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		// args not a list, env value not a string, enabled not a boolean, headers value
		// not a string: four malformations, each named.
		assertThat(result.issuesWithCode("MCP_SERVERS_MALFORMED")).hasSize(4);
	}

	@Test
	void refusesAMappingThatIsNotAMapping(@TempDir Path dir) throws Exception {
		writePack(dir);
		mcpJson(dir, "{ \"mcpServers\": [\"search-web\"] }");

		assertThat(validator.validate(dir).issuesWithCode("MCP_SERVERS_MALFORMED")).hasSize(1);
	}

	@Test
	void refusesAServerEntryThatIsNotAMapping(@TempDir Path dir) throws Exception {
		writePack(dir);
		mcpJson(dir, "{ \"mcpServers\": { \"search-web\": \"npx\" } }");

		assertThat(validator.validate(dir).issuesWithCode("MCP_SERVERS_MALFORMED")).hasSize(1);
	}

	@Test
	void refusesAServerWithNoName(@TempDir Path dir) throws Exception {
		writePack(dir);
		mcpJson(dir, """
				{
				  "mcpServers": {
				    "": { "type": "stdio", "command": "npx" }
				  }
				}
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("MCP_SERVERS_SERVER_UNNAMED")).hasSize(1);
	}

	@Test
	void reportsThatAnUnreadableFileCannotBeRead(@TempDir Path dir) throws Exception {
		writePack(dir);
		Files.writeString(dir.resolve("mcp.json"), "{ \"mcpServers\": [ broken ");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("PARSE_ERROR");
		assertThat(issues).isNotEmpty();
		assertThat(issues.get(0).message()).contains("mcp.json");
	}

	// --- the rewrite note ----------------------------------------------------

	@Test
	void reportsThatAnMcpFileWillNotSurviveARewrite(@TempDir Path dir) throws Exception {
		writePack(dir);
		mcpJson(dir, """
				{
				  "mcpServers": {
				    "search-web": { "type": "stdio", "command": "npx" }
				  }
				}
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.issuesWithCode("MCP_FILE_NOT_PRESERVED_ON_REWRITE")).hasSize(1);
		// The advisory is not a refusal: the pack validates and deploys with the note.
		assertThat(result.isValid()).isTrue();
	}

	@Test
	void saysNothingAboutAnMcpFileThePackDoesNotCarry(@TempDir Path dir) throws Exception {
		writePack(dir);

		assertThat(validator.validate(dir).issuesWithCode("MCP_FILE_NOT_PRESERVED_ON_REWRITE")).isEmpty();
	}

	// --- fixtures ------------------------------------------------------------

	private static void writePack(Path dir) throws IOException {
		new AgentSpecWriter().write(SampleAgentSpecs.singleStep(), dir);
	}

	private static void mcpJson(Path dir, String content) throws IOException {
		Files.writeString(dir.resolve("mcp.json"), content);
	}

	/**
	 * The findings apart from the rewrite note, which any pack carrying the file earns
	 * whatever else it gets right.
	 * @param result the validation outcome
	 * @return the issues left once the rewrite note is set aside
	 */
	private static List<ValidationIssue> apartFromRewriteNote(ValidationResult result) {
		return result.issues()
			.stream()
			.filter((issue) -> !"MCP_FILE_NOT_PRESERVED_ON_REWRITE".equals(issue.code()))
			.toList();
	}

}
