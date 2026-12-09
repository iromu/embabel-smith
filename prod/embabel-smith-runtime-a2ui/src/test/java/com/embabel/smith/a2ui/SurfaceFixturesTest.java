/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import java.nio.file.Files;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.embabel.smith.common.model.Presentation;
import com.embabel.smith.common.trace.TraceRecord;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Writes the emitter's output for the rendered flows and for the fallback to
 * target/a2ui/, where the frontend's headless renderer tests read them. The fixtures are
 * the emitter's live output on this run, not committed copies, so the renderer tests
 * assert against what the emitter actually produces.
 */
class SurfaceFixturesTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@Test
	void theRenderedFlowsAndTheFallbackAreWrittenForTheHeadlessTests() throws Exception {
		var emitter = new A2uiEmitter();
		var fallback = Fixtures.write("emitted-fallback", emitter.emit(success("run-fallback"), null, null));
		var detail = Fixtures.write("emitted-detail",
				emitter.emit(success("run-detail"), new Presentation("detail", Map.of()), null));
		var list = Fixtures.write("emitted-list", emitter.emit(success("run-list"),
				new Presentation("list", Map.of("title", "Title", "body", "Body")), listOutput()));
		var compare = Fixtures.write("emitted-compare", emitter.emit(success("run-compare"),
				new Presentation("compare", Map.of("title", "Title", "body", "Body")), listOutput()));
		var form = Fixtures.write("emitted-form",
				emitter.emit(success("run-form"), new Presentation("form", Map.of("topic", "TopicBrief")), null));
		var timeline = Fixtures.write("emitted-timeline",
				emitter.emit(success("run-timeline"), new Presentation("timeline", Map.of()), null));
		assertThat(List.of(fallback, detail, list, compare, form, timeline)).allMatch(Files::exists);
	}

	private static TraceRecord success(String runId) {
		return new TraceRecord(runId, Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs/explainer", null, null),
				new TraceRecord.PackRef("explainer", "hash-explainer"), "explainerComplete", "input", "GOAP",
				"standard", List.of(new TraceRecord.StepRecord("writeExplainer", "completed", 10L, "wrote")), true,
				null, "excerpt");
	}

	private static ArrayNode listOutput() {
		var items = MAPPER.createArrayNode();
		items.addObject().put("title", "First").put("body", "First body");
		items.addObject().put("title", "Second").put("body", "Second body");
		return items;
	}

}
