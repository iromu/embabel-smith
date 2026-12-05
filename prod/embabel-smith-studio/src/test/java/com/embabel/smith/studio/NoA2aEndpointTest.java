/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The studio exposes no A2A surface by default: the opt-in flag and the runtime's
 * exclusion of the library's own auto-configuration are in
 * {@code docs/architecture/runtime.md} (A2A surface). {@link A2aEndpointWhenEnabledTest}
 * is the other half of the claim.
 *
 * <p>
 * <b>Why the assertion is on the mappings and not on a 404.</b> It cannot be a 404:
 * {@code SpaWebConfig} maps the frontend catch-all with an {@code index.html} fallback,
 * so every unmapped path in this application answers 200, and 405 to a POST. Measured:
 * {@code GET /a2a/.well-known/agent.json} answered 200 and {@code POST /a2a} answered 405
 * with no A2A code anywhere on the classpath. So the test asks the two questions that
 * actually distinguish the cases — no request mapping is registered under {@code /a2a},
 * and the card route does not answer with an agent card.
 *
 * <p>
 * The web-application-type property is stated explicitly because without it the test
 * context comes up non-web in this module and there are no request mappings to inspect.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1",
				"OPENAI_CUSTOM_API_KEY=sk-studio-test", "OPENAI_CUSTOM_MODELS=studio-test-model",
				"embabel.models.default-llm=studio-test-model", })
class NoA2aEndpointTest {

	private static final String AGENT_CARD_PATH = "/a2a/.well-known/agent.json";

	@LocalServerPort
	private int port;

	@Autowired
	private ApplicationContext context;

	@Test
	void noRequestMappingIsRegisteredUnderTheA2aPath() {
		RequestMappingHandlerMapping mappings = this.context.getBean(RequestMappingHandlerMapping.class);

		assertThat(mappings.getHandlerMethods().keySet()).as("mappings registered under /a2a")
			.noneMatch((info) -> info.toString().contains("/a2a"));
	}

	@Test
	void theAgentCardRouteDoesNotAnswerWithAnAgentCard() {
		String body = get(AGENT_CARD_PATH);

		// The frontend shell answers here for every unmapped path; an agent card carries
		// the protocol version and the endpoint URL.
		assertThat(body).doesNotContain("protocolVersion").doesNotContain("\"capabilities\"");
	}

	private String get(String path) {
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port + path))
				.GET()
				.build();
			return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString()).body();
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

}
