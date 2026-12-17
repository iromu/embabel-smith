/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.specformat.model.Presentation;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.junit.jupiter.api.Test;

import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The stand-in declares a flow the default renders differently, so a dropped declaration
 * fails here.
 */
class DeclaredPresentationReachesTheEmitterTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@Test
	void theRunEndpointRendersTheRunsDeclaration() throws Exception {
		var runService = mock(AgentSpecRunService.class);
		when(runService.run(any(), any(), any(), any(), any()))
			.thenReturn(new AgentSpecRunService.RunResult(true, "the brief", null, trace("run-the-declared-flow"),
					List.of(), new Presentation("form", Map.of("topic", "TopicBrief"))));

		var controller = new A2uiController(runService,
				new EmbabelSmithProperties(List.of("folder:../../../agent-specs"), "HIGH", null, null));
		var mvc = MockMvcBuilders.standaloneSetup(controller).build();

		var result = mvc
			.perform(get("/api/run").param("goal", "topicBriefProduced").param("input", "quantum computing"))
			.andExpect(status().isOk())
			.andReturn();

		var messages = MAPPER.readTree(result.getResponse().getContentAsString());
		// The declaration selected the flow: the form surface, where a lost declaration
		// would have answered with the run record's default surface under the run's id.
		assertThat(messages.get(0).get("createSurface").get("surfaceId").asText()).isEqualTo("form-surface");
		var components = messages.get(1).get("updateComponents").get("components");
		var field = componentById(components, "field_topic");
		assertThat(field.get("component").asText()).isEqualTo("TextField");
		assertThat(field.get("value").get("@path").asText()).isEqualTo("/form/topic");
	}

	private static JsonNode componentById(JsonNode components, String id) {
		for (var component : components) {
			if (component.get("id").asText().equals(id)) {
				return component;
			}
		}
		throw new AssertionError("no component with id " + id);
	}

	private static TraceRecord trace(String runId) {
		return new TraceRecord(runId, Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs/topic-brief", null, null),
				new TraceRecord.PackRef("topic-brief", "hash-topic-brief"), "topicBriefProduced", "quantum computing",
				"GOAP", "HIGH", List.of(new TraceRecord.StepRecord("writeBrief", "completed", 10L, "wrote")), true,
				null, "the brief");
	}

}
