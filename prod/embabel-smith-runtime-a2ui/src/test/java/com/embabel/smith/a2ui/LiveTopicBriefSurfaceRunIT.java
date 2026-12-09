/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The live leg of the product path: POST /api/action executes the catalog's topic-brief
 * pack against the configured OpenAI-compatible endpoint, and the response is the run's
 * real trace rendered through the pack's declared detail flow. Skipped unless
 * {@code OPENAI_CUSTOM_BASE_URL} is set — the model endpoint is fully env-driven, exactly
 * as the runtime's own live tests gate.
 *
 * <p>
 * What the run costs is what a trace record carries and nothing more: the step's wall
 * duration in milliseconds, asserted positive and rendered on the surface's step row. The
 * record carries no token count, so no token cost is claimed here.
 */
@SpringBootTest
@Tag("live")
@EnabledIfEnvironmentVariable(named = "OPENAI_CUSTOM_BASE_URL", matches = ".+")
class LiveTopicBriefSurfaceRunIT {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@Autowired
	private WebApplicationContext context;

	private MockMvc mvc;

	@BeforeEach
	void buildMockMvc() {
		this.mvc = MockMvcBuilders.webAppContextSetup(this.context).build();
	}

	@Test
	void theActionEndpointRunsTheDeclaredPackAgainstTheLiveModel() throws Exception {
		var body = MAPPER.writeValueAsString(Map.of("context", Map.of("topic", "quantum computing"), "metadata",
				Map.of("goal", "topicBriefProduced")));
		var response = this.mvc.perform(post("/api/action").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		var messages = MAPPER.readTree(response);
		assertThat(messages).hasSize(3);
		var surfaceId = messages.get(0).get("createSurface").get("surfaceId").asText();
		assertThat(surfaceId).isNotBlank();
		assertThat(messages.get(1).get("updateComponents").get("surfaceId").asText()).isEqualTo(surfaceId);
		assertThat(messages.get(2).get("updateDataModel").get("surfaceId").asText()).isEqualTo(surfaceId);
		var value = messages.get(2).get("updateDataModel").get("value");
		assertThat(value.get("goal").asText()).isEqualTo("topicBriefProduced");
		assertThat(value.get("input").asText()).contains("quantum computing");
		assertThat(value.get("output").asText()).isNotBlank();
		assertThat(value.has("error")).isFalse();
		var steps = value.get("steps");
		assertThat(steps).hasSize(1);
		assertThat(steps.get(0).get("name").asText()).isEqualTo("writeBrief");
		assertThat(steps.get(0).get("status").asText()).isEqualTo("completed");
		assertThat(steps.get(0).get("durationMs").asLong()).isPositive();
	}

}
