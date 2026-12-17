/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FinishedRunIsNeverResumedTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@Test
	void theContinuationStartsAFreshRunAndTouchesNothingElse() throws Exception {
		var runService = mock(AgentSpecRunService.class);
		// The engine answers the action with a fresh run: its own identifier, its own
		// trace.
		when(runService.run(any(), any(), any(), any(), any())).thenReturn(new AgentSpecRunService.RunResult(true,
				"the brief", null, trace("run-the-action-starts"), List.of(), null));

		var controller = new A2uiController(runService,
				new EmbabelSmithProperties(List.of("folder:../../../agent-specs"), "HIGH", null, null));
		var mvc = MockMvcBuilders.standaloneSetup(controller).build();

		// An action arrives after the run that produced the surface has finished. The
		// request carries the message, the resolved selections and the metadata keys —
		// and no run identity.
		var result = mvc
			.perform(post("/api/action").contentType(MediaType.APPLICATION_JSON)
				.content(
						"""
								{"userMessage":"explain the widget","context":{"topic":"quantum-widget"},"metadata":{"goal":"explainerComplete","planner":"GOAP"}}
								"""))
			.andExpect(status().isOk())
			.andReturn();

		// The continuation travels the existing request shape: the goal and the planner
		// under the keys the handler reads, the message and the selections as the input.
		verify(runService).run("folder:../../../agent-specs", "explainerComplete",
				"explain the widget\ntopic: quantum-widget", "GOAP", TrustTier.HIGH);
		// Nothing else is touched: the one ask of the engine is a fresh run — no resume
		// is attempted, and there is no resume to attempt.
		verifyNoMoreInteractions(runService);

		// The fresh run answers: its own identifier carries the surface.
		var messages = MAPPER.readTree(result.getResponse().getContentAsString());
		assertThat(messages.get(0).get("createSurface").get("surfaceId").asText()).isEqualTo("run-the-action-starts");
	}

	private static TraceRecord trace(String runId) {
		return new TraceRecord(runId, Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs/explainer", null, null),
				new TraceRecord.PackRef("explainer", "hash-explainer"), "explainerComplete",
				"explain the widget\ntopic: quantum-widget", "GOAP", "HIGH",
				List.of(new TraceRecord.StepRecord("writeExplainer", "completed", 10L, "wrote")), true, null,
				"the brief");
	}

}
