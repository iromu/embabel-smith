/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.iromu.embabel.smith.specformat.model.McpServerDeclaration;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class McpDeclarationExpanderTest {

	@Nested
	class FromTheEnvironment {

		@Test
		void anOperatingSystemVariableResolves() {
			Assumptions.assumeTrue(System.getenv("HOME") != null);
			var server = new McpServerDeclaration("http", null, List.of(), Map.of(), "${HOME}/mcp", Map.of(), null);

			var expanded = new McpDeclarationExpander(new StandardEnvironment()).expand(server);

			assertThat(expanded.url()).isEqualTo(System.getenv("HOME") + "/mcp");
		}

		@Test
		void aSpringPropertyValueResolves() {
			var server = new McpServerDeclaration("http", null, List.of(), Map.of(), "${api.base-url}/mcp", Map.of(),
					null);

			var expanded = expanderWith("api.base-url", "https://api.example.com").expand(server);

			assertThat(expanded.url()).isEqualTo("https://api.example.com/mcp");
		}

	}

	@Nested
	class WhenTheVariableIsSet {

		@Test
		void theReferenceResolvesToItsValue() {
			var server = new McpServerDeclaration("stdio", "${RUNNER}", List.of(), Map.of(), null, Map.of(), null);

			var expanded = expanderWith("RUNNER", "bunx").expand(server);

			assertThat(expanded.command()).isEqualTo("bunx");
		}

		@Test
		void anEmptyValueCountsAsSet() {
			var server = new McpServerDeclaration("http", null, List.of(), Map.of(),
					"${BASE_URL:-https://mcp.example.com}/mcp", Map.of(), null);

			var expanded = expanderWith("BASE_URL", "").expand(server);

			assertThat(expanded.url()).isEqualTo("/mcp");
		}

	}

	@Nested
	class WhenTheVariableIsUnset {

		@Test
		void theDefaultTakesOver() {
			var server = new McpServerDeclaration("http", null, List.of(), Map.of(), "${MISSING_TOKEN:-tok}/mcp",
					Map.of(), null);

			var expanded = expanderWith().expand(server);

			assertThat(expanded.url()).isEqualTo("tok/mcp");
		}

		@Test
		void theSpringDefaultSpellingTakesOver() {
			var server = new McpServerDeclaration("http", null, List.of(), Map.of(), "${MISSING_TOKEN:tok}/mcp",
					Map.of(), null);

			var expanded = expanderWith().expand(server);

			assertThat(expanded.url()).isEqualTo("tok/mcp");
		}

		@Test
		void aDefaultCarryingColonsSurvives() {
			var server = new McpServerDeclaration("http", null, List.of(), Map.of(),
					"${AUTO_ONTOLOGY_URL:-http://localhost:3003}", Map.of(), null);

			var expanded = expanderWith().expand(server);

			assertThat(expanded.url()).isEqualTo("http://localhost:3003");
		}

		@Test
		void theReferenceGoesAsWrittenWhenItCarriesNoDefault() {
			var server = new McpServerDeclaration("stdio", "npx", List.of(), Map.of("API_KEY", "${API_KEY}"), null,
					Map.of(), null);

			var expanded = expanderWith().expand(server);

			assertThat(expanded.env()).containsEntry("API_KEY", "${API_KEY}");
		}

	}

	@Nested
	class AcrossTheDeclaration {

		@Test
		void everyFieldTheTransportTakesIsExpanded() {
			var server = new McpServerDeclaration("stdio", "${RUNNER}", List.of("-y", "${PKG}"),
					Map.of("SEARCH_TOKEN", "${TOKEN}"), null, Map.of("Authorization", "Bearer ${TOKEN}"), null);

			var expanded = expanderWith("RUNNER", "bunx", "PKG", "server-pkg", "TOKEN", "tok").expand(server);

			assertThat(expanded.command()).isEqualTo("bunx");
			assertThat(expanded.args()).containsExactly("-y", "server-pkg");
			assertThat(expanded.env()).containsEntry("SEARCH_TOKEN", "tok");
			assertThat(expanded.headers()).containsEntry("Authorization", "Bearer tok");
		}

		@Test
		void mapKeysStayAsWritten() {
			var server = new McpServerDeclaration("stdio", "npx", List.of(), Map.of("${KEY_NAME}", "v"), null,
					Map.of("X-${HEADER}-Key", "v"), null);

			var expanded = expanderWith("KEY_NAME", "OTHER", "HEADER", "Other").expand(server);

			assertThat(expanded.env()).containsOnlyKeys("${KEY_NAME}");
			assertThat(expanded.headers()).containsOnlyKeys("X-${HEADER}-Key");
		}

		@Test
		void severalReferencesInOneValueAllResolve() {
			var server = new McpServerDeclaration("http", null, List.of(), Map.of(), "${A:-x}/${B:-y}", Map.of(), null);

			var expanded = expanderWith("A", "1").expand(server);

			assertThat(expanded.url()).isEqualTo("1/y");
		}

		@Test
		void aDeclarationWithoutReferencesIsUnchanged() {
			var server = new McpServerDeclaration("stdio", "npx", List.of("-y", "server"), Map.of("K", "v"), null,
					Map.of("H", "v"), null);

			var expanded = expanderWith().expand(server);

			assertThat(expanded.command()).isEqualTo("npx");
			assertThat(expanded.args()).containsExactly("-y", "server");
			assertThat(expanded.env()).containsEntry("K", "v");
			assertThat(expanded.headers()).containsEntry("H", "v");
		}

	}

	private McpDeclarationExpander expanderWith(String... nameValuePairs) {
		var values = new LinkedHashMap<String, Object>();
		for (var i = 0; i < nameValuePairs.length; i += 2) {
			values.put(nameValuePairs[i], nameValuePairs[i + 1]);
		}
		var environment = new StandardEnvironment();
		environment.getPropertySources().addFirst(new MapPropertySource("test", values));
		return new McpDeclarationExpander(environment);
	}

}
