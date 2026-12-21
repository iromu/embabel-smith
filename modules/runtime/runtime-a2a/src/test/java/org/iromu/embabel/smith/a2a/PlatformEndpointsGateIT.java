/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The gate over the webmvc starter's endpoints, proved over HTTP on a served boot: the
 * switches the library gives no controller of its own. A refused path answers the
 * server's own 404, the same body an unmapped path gets.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = EmbabelSmithA2aApplication.class,
		properties = { "spring.main.web-application-type=SERVLET" })
class PlatformEndpointsGateIT {

	private static final String PLATFORM_INFO = "/api/v1/platform-info";

	private static final List<String> INTROSPECTION_PATHS = List.of(PLATFORM_INFO, PLATFORM_INFO + "/agents",
			PLATFORM_INFO + "/goals", PLATFORM_INFO + "/actions", PLATFORM_INFO + "/conditions",
			PLATFORM_INFO + "/models", PLATFORM_INFO + "/tool-groups");

	private static final Path TRACE_DIR = createTempDir("embabel-smith-platform-endpoints-gate-");

	@LocalServerPort
	private int port;

	@DynamicPropertySource
	static void traceDir(DynamicPropertyRegistry registry) {
		registry.add("embabel-smith.trace-dir", TRACE_DIR::toString);
	}

	@Nested
	@DisplayName("with no switch stated, the library answers as it always has")
	class DefaultsAnswer {

		@Test
		void everyIntrospectionPathAnswers() {
			for (String path : INTROSPECTION_PATHS) {
				assertThat(get(path).statusCode()).as("GET %s", path).isEqualTo(200);
			}
		}

	}

	@Nested
	@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
			classes = EmbabelSmithA2aApplication.class,
			properties = { "spring.main.web-application-type=SERVLET",
					"embabel-smith.platform-endpoints.platform-info.goals=false" })
	@DisplayName("with one introspection path switched off")
	class OneIntrospectionPathSwitchedOff {

		@Test
		void onlyTheSwitchedOffPathIsRefused() {
			assertThat(get(PLATFORM_INFO + "/goals").statusCode()).as("the switched-off one").isEqualTo(404);
			assertThat(get(PLATFORM_INFO + "/agents").statusCode()).as("its siblings answer").isEqualTo(200);
			assertThat(get(PLATFORM_INFO).statusCode()).as("the summary answers").isEqualTo(200);
			assertThat(get("/nope").statusCode()).as("an unmapped path answers as before").isEqualTo(404);
		}

	}

	@Nested
	@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
			classes = EmbabelSmithA2aApplication.class,
			properties = { "spring.main.web-application-type=SERVLET",
					"embabel-smith.platform-endpoints.platform-info.enabled=false" })
	@DisplayName("with the introspection family switched off")
	class TheIntrospectionFamilySwitchedOff {

		@Test
		void everyIntrospectionPathIsRefused() {
			// Every answer is a 404 the server itself returned, so the refusals are the
			// gate's and not a boot that failed to come up.
			for (String path : INTROSPECTION_PATHS) {
				assertThat(get(path).statusCode()).as("GET %s", path).isEqualTo(404);
			}
		}

	}

	@Nested
	@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
			classes = EmbabelSmithA2aApplication.class,
			properties = { "spring.main.web-application-type=SERVLET", "embabel-smith.platform-endpoints.enabled=false",
					"embabel-smith.a2a.enabled=true", "embabel-smith.trust-tier=STANDARD" })
	@DisplayName("with the whole starter switched off")
	class TheCollectiveSwitchOff {

		private static final Path LIBRARY = A2aTestPacks.library(createTempDir("embabel-smith-platform-gate-lib-"),
				"extract", "explain");

		@DynamicPropertySource
		static void source(DynamicPropertyRegistry registry) {
			registry.add("embabel-smith.source", () -> "folder:" + LIBRARY);
		}

		@Test
		void everyIntrospectionPathIsRefused() {
			for (String path : INTROSPECTION_PATHS) {
				assertThat(get(path).statusCode()).as("GET %s", path).isEqualTo(404);
			}
		}

		@Test
		void theRootPageIsNotPartOfWhatTheSwitchRefuses() {
			// The gate governs the starter's endpoints and nothing else: the module's own
			// root page keeps answering on the same boot that refuses every introspection
			// path.
			assertThat(get("/").statusCode()).isEqualTo(200);
		}

	}

	private HttpResponse<String> get(String path) {
		return send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + path))
			.header("Accept", "application/json")
			.GET()
			.build());
	}

	private static HttpResponse<String> send(HttpRequest request) {
		try {
			return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static Path createTempDir(String prefix) {
		try {
			return Files.createTempDirectory(prefix);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
