/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import com.embabel.agent.core.AgentPlatform;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.iromu.embabel.smith.common.trace.TraceRecord;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Boots the whole showcase web surface — the static page's two endpoints plus the
 * platform's own introspection controllers the webmvc starter registers — and proves it
 * comes up offline: the inert model endpoint in application.yml means no model is
 * contacted, yet the platform answers. This is the check that the web leg is not just
 * wired but bootable. MockMvc is built by hand because Spring Boot 4 no longer ships the
 * {@code @AutoConfigureMockMvc} convenience, and the bodies are parsed with Jackson
 * rather than JsonPath because the endpoints return bare wire-message arrays.
 */
@SpringBootTest
@Import(ShowcaseApplicationIT.FakeRunConfiguration.class)
class ShowcaseApplicationIT {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@Autowired
	private WebApplicationContext context;

	private MockMvc mvc;

	@BeforeEach
	void buildMockMvc() {
		this.mvc = MockMvcBuilders.webAppContextSetup(this.context).build();
	}

	@Test
	void theShowcaseEndpointReturnsTheCatalogSurface() throws Exception {
		var body = this.mvc.perform(get("/api/showcase"))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		var messages = MAPPER.readTree(body);
		assertThat(messages.isArray()).isTrue();
		assertThat(messages).hasSize(3);
		assertThat(messages.get(0).get("createSurface").get("surfaceId").asText())
			.isEqualTo(CatalogShowcase.SURFACE_ID);
	}

	@Test
	void theActionEndpointReturnsTheFollowUpRunItStarts() throws Exception {
		var body = "{\"action\":\"submit\",\"context\":{\"topic\":\"quantum computing\"}}";
		var response = this.mvc.perform(post("/api/action").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		var messages = MAPPER.readTree(response);
		assertThat(messages).hasSize(3);
		assertThat(messages.get(0).get("createSurface").get("surfaceId").asText())
			.isEqualTo(FakeRunConfiguration.RUN_ID);
		var value = messages.get(2).get("updateDataModel").get("value");
		assertThat(value.get("goal").asText()).isEqualTo(A2uiEmitter.FOLLOW_UP_GOAL);
		assertThat(value.get("input").asText()).contains("quantum computing");
		assertThat(value.get("output").asText()).isNotBlank();
		assertThat(value.has("error")).isFalse();
	}

	@Test
	void thePlatformIntrospectionEndpointAnswers() throws Exception {
		var body = this.mvc.perform(get("/api/v1/platform-info"))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		var info = MAPPER.readTree(body);
		assertThat(info.has("agentCount")).isTrue();
		assertThat(info.has("models")).isTrue();
	}

	/**
	 * Stands the run service in for the offline suite: the endpoint must still render a
	 * real-shaped trace, but no model call may leave the JVM. The canned record echoes
	 * the goal and input the controller handed the service, so the endpoint's assertions
	 * still prove the action resolved into the run it asked for.
	 */
	@TestConfiguration
	static class FakeRunConfiguration {

		static final String RUN_ID = "run-offline-fake";

		@Bean
		@Primary
		AgentSpecRunService fakeRunService(AgentPlatform platform) {
			return new AgentSpecRunService(platform, Path.of("target", "a2ui-test-traces.jsonl")) {

				@Override
				public RunResult run(String sourceUri, String goal, String input, String plannerOverride,
						TrustTier tier) {
					var brief = "# Brief\n\nThe brief the fake run produced, offline.";
					var record = new TraceRecord(RUN_ID, Instant.now(),
							new TraceRecord.SourceRef(sourceUri, null, null),
							new TraceRecord.PackRef("topic-brief", "offline"), goal, input, "GOAP", "standard",
							List.of(new TraceRecord.StepRecord("writeBrief", "completed", 1L, "wrote the brief")), true,
							null, brief);
					return new RunResult(true, brief, null, record);
				}
			};
		}

	}

}
