/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio;

import com.embabel.agent.a2a.server.AgentCardHandler;
import com.embabel.smith.a2a.SourceDerivedAgentCardHandler;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The other half of {@link NoA2aEndpointTest}: with {@code smith.a2a.enabled=true} the
 * studio really does host the A2A surface, and hosts the Smith card handler rather than
 * the library's Autonomy-backed one, which skips the trust-tier gate and trace record
 * ({@code docs/architecture/runtime.md}, A2A surface). A second handler would mean two
 * {@code /a2a} mappings and an ambiguous boot failure, so the single-handler count is
 * also the surface's identity check.
 *
 * <p>
 * The card <em>document</em> is deliberately not asserted here — it derives from
 * {@code smith.a2a.source}, a spec folder this module does not own; it is asserted over
 * HTTP by {@code embabel-smith-runtime}'s {@code A2aAgentCardTest}, and end to end by
 * {@code make run-a2a}.
 *
 * <p>
 * The web-application-type property is stated for the same reason
 * {@code NoA2aEndpointTest} states it: without it the test context comes up non-web and
 * there are no mappings to inspect. It is not what turns the surface on — the flag is.
 *
 * @author Ivan Rodriguez
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = { "smith.a2a.enabled=true", "spring.main.web-application-type=SERVLET",
				"OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=sk-studio-test",
				"OPENAI_CUSTOM_MODELS=studio-test-model", "embabel.models.default-llm=studio-test-model", })
class A2aEndpointWhenEnabledTest {

	@Autowired
	private ApplicationContext context;

	@Test
	void theCardHandlerIsTheSourceDerivedOneAndThereIsOnlyOne() {
		assertThat(this.context.getBeanNamesForType(AgentCardHandler.class)).as("card handlers").hasSize(1);
		assertThat(this.context.getBean(AgentCardHandler.class)).isInstanceOf(SourceDerivedAgentCardHandler.class);
	}

	@Test
	void requestMappingsAreRegisteredUnderTheA2aPath() {
		RequestMappingHandlerMapping mappings = this.context.getBean(RequestMappingHandlerMapping.class);

		assertThat(mappings.getHandlerMethods().keySet()).as("mappings registered under /a2a")
			.anyMatch((info) -> info.toString().contains("/a2a"));
	}

}
