/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.iromu.embabel.smith.common.trace.TraceRecord;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The other half of the interactive leg: the run a submission starts, rendered back into
 * a surface. The frontend test dispatches a real click and reads this fixture, so the
 * browser and the emitter meet on one action rather than on two descriptions of it.
 *
 * <p>
 * The second run is recorded as a completed run of the pack the form belongs to, carrying
 * the submitted values as its input — which is what makes the rendering evidence that a
 * person's action became a run, rather than a form that only looks like it does.
 */
class FollowUpRenderingTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static TraceRecord secondRun(String input) {
		return new TraceRecord("run-follow-up", Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs/topic-brief", null, null),
				new TraceRecord.PackRef("topic-brief", "hash-topic-brief"), A2uiEmitter.FOLLOW_UP_GOAL, input, "GOAP",
				"standard", List.of(new TraceRecord.StepRecord("writeBrief", "completed", 40L, "wrote the brief")),
				true, null, "A brief about quantum computing for a general technical reader.");
	}

	@Nested
	class TheRenderedAnswer {

		@Test
		void theSecondRunsInputAndOutputBothReachTheSurface() throws IOException {
			var followUp = new A2uiEmitter().followUpFrom("submit", Map.of("topic", "quantum computing")).orElseThrow();
			var record = secondRun(followUp.input());
			var emitted = new A2uiEmitter().emit(record, new Presentation("detail", Map.of()), null);
			Fixtures.write("follow-up-detail", emitted);

			var dataModel = emitted.get(2).get("updateDataModel").get("value");
			assertThat(dataModel.get("goal").asText()).isEqualTo(A2uiEmitter.FOLLOW_UP_GOAL);
			assertThat(dataModel.get("output").asText()).contains("brief about quantum computing");
			// The submitted value is the second run's input, so it has to be visible
			// somewhere.
			assertThat(emitted.toString()).contains("quantum computing");
		}

		@Test
		void theAnswerIsADetailSurfaceNotAnotherForm() throws IOException {
			var followUp = new A2uiEmitter().followUpFrom("submit", Map.of("topic", "t")).orElseThrow();
			var emitted = new A2uiEmitter().emit(secondRun(followUp.input()), new Presentation("detail", Map.of()),
					null);

			var components = emitted.get(1).get("updateComponents").get("components");
			var ids = new java.util.ArrayList<String>();
			components.forEach((component) -> ids.add(component.get("id").asText()));
			assertThat(ids).doesNotContain("submit");
			assertThat(emitted.get(0).get("createSurface").get("surfaceId").asText()).isEqualTo("run-follow-up");
		}

	}

	@Nested
	class WhatTheActionWasNot {

		@Test
		void anUnrelatedActionProducesNoSecondRun() {
			assertThat(new A2uiEmitter().followUpFrom("cancel", Map.of("topic", "t"))).isEmpty();
		}

	}

}
