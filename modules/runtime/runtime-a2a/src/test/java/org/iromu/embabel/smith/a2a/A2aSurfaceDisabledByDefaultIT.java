/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import com.embabel.agent.a2a.server.AgentCardHandler;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SERVLET is stated: a non-web context has no request mappings, and the mapping assertion
 * would pass vacuously.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = A2aTestApplication.class,
		properties = { "spring.main.web-application-type=SERVLET", "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1",
				"OPENAI_CUSTOM_API_KEY=sk-a2a-test", "OPENAI_CUSTOM_MODELS=a2a-test-model",
				"embabel.models.default-llm=a2a-test-model", })
class A2aSurfaceDisabledByDefaultIT {

	@Autowired
	private ApplicationContext context;

	@Test
	void noAgentCardPageControllerIsRegisteredWhenTheSurfaceIsNotEnabled() {
		assertThat(this.context.getBeanNamesForType(AgentCardPageController.class))
			.as("root page controller with embabel-smith.a2a.enabled unset")
			.isEmpty();
	}

	@Test
	void noAgentCardHandlerBeanIsRegisteredWhenTheSurfaceIsNotEnabled() {
		assertThat(this.context.getBeanNamesForType(AgentCardHandler.class))
			.as("card handlers with embabel-smith.a2a.enabled unset")
			.isEmpty();
	}

	@Test
	void noRequestMappingIsRegisteredUnderTheA2aPathWhenTheSurfaceIsNotEnabled() {
		RequestMappingHandlerMapping mappings = this.context.getBean(RequestMappingHandlerMapping.class);

		assertThat(mappings.getHandlerMethods().keySet()).as("mappings registered under /a2a")
			.noneMatch((info) -> info.toString().contains("/" + A2aConfiguration.ENDPOINT_PATH));
	}

}
