/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.embabel.smith.common.model.Presentation;
import com.embabel.smith.common.trace.TraceRecord;
import com.embabel.smith.runtime.AgentSpecRunService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The run endpoint renders the presentation the run's pack declared, not a constant: the
 * controller hands the emitter the declaration the run service resolved from the goal's
 * pack, so a declaring pack's flow reaches the surface through the same path every run
 * travels.
 *
 * <p>
 * The stand-in run declares a flow the emitter renders differently from the default, so a
 * dropped declaration — the controller passing nothing to the emitter — fails here: the
 * response would be the run record's default surface under the run's id instead of the
 * declared flow's. The catalog's declaring pack names {@code detail}, which renders
 * through the same run surface as the default presentation; the flows that pick a
 * distinct shape are what make the pass-through observable, and A2uiEmitterTest pins what
 * each flow composes.
 *
 * @author Ivan Rodriguez
 */
class DeclaredPresentationReachesTheEmitterTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@Test
	void theRunEndpointRendersTheRunsDeclaration() throws Exception {
		var runService = mock(AgentSpecRunService.class);
		when(runService.run(any(), any(), any(), any(), any()))
			.thenReturn(new AgentSpecRunService.RunResult(true, "the brief", null, trace("run-the-declared-flow"),
					List.of(), new Presentation("form", Map.of("topic", "TopicBrief"))));

		var controller = new A2uiController(runService, "folder:../../agent-specs", "HIGH");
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
