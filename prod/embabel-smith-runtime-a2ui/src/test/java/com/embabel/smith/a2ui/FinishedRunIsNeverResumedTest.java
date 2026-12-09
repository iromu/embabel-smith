/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.embabel.smith.common.trace.TraceRecord;
import com.embabel.smith.runtime.AgentSpecRunService;
import com.embabel.smith.runtime.core.TrustTier;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The continuation against the standing ruling: an action that arrives after a run has
 * finished starts a new run through the request shape that already exists, and touches
 * nothing else. The action's message and resolved selections become the run's input; the
 * goal and the planner travel under the metadata keys the A2A handler already reads; the
 * run service is asked for a fresh run and nothing more — the action carries no run
 * identity to resume with, and the service exposes no resume to call.
 *
 * <p>
 * ActionStartsANewRunIT proves the same mapping against the real engine; this test pins
 * the call shape, so a drift in what the continuation asks of the engine fails here
 * before the end-to-end leg sees it.
 *
 * @author Ivan Rodriguez
 */
class FinishedRunIsNeverResumedTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@Test
	void theContinuationStartsAFreshRunAndTouchesNothingElse() throws Exception {
		var runService = mock(AgentSpecRunService.class);
		// The engine answers the action with a fresh run: its own identifier, its own
		// trace.
		when(runService.run(any(), any(), any(), any(), any())).thenReturn(new AgentSpecRunService.RunResult(true,
				"the brief", null, trace("run-the-action-starts"), List.of(), null));

		var controller = new A2uiController(runService, "folder:../../agent-specs", "HIGH");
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
		verify(runService).run("folder:../../agent-specs", "explainerComplete",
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
