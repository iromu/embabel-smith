/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.nio.file.Files;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.iromu.embabel.smith.runtime.a2ui.A2uiEmitter;
import org.iromu.embabel.smith.specformat.model.Presentation;
import org.iromu.embabel.smith.specformat.model.ResponseWidget;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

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
		var response = Fixtures.write("emitted-response", emitter.emit(success("run-response"),
				new Presentation("detail", Map.of(), ontologyResponse()), ontologyOutput()));
		assertThat(List.of(fallback, detail, list, compare, form, timeline, response)).allMatch(Files::exists);
	}

	// The auto-ontology answer shape and the pack's own response mapping, so the headless
	// test
	// renders the same surface the runtime emits for a structured goal output.
	private static JsonNode ontologyOutput() {
		var rows = MAPPER.createArrayNode();
		rows.addObject().put("ts", "2026-03-12 22:00:00").put("pnl", 1250.5);
		rows.addObject().put("ts", "2026-03-12 21:00:00").put("pnl", 1180.25);
		rows.addObject().put("ts", "2026-03-12 20:00:00").put("pnl", 990.0);
		var output = MAPPER.createObjectNode();
		output.put("question", "what was the last pnl");
		output.put("answer", "The most recent profit-and-loss snapshot is from 2026-03-12 22:00.");
		output.put("sql", "SELECT ts, pnl FROM main.pnl ORDER BY ts DESC LIMIT 3");
		output.set("rows", rows);
		output.put("row_count", 3);
		output.put("truncated", false);
		output.put("reasoning", "Queried main.pnl for the latest snapshots.");
		return output;
	}

	private static Map<String, ResponseWidget> ontologyResponse() {
		var response = new LinkedHashMap<String, ResponseWidget>();
		response.put("question", new ResponseWidget("text", null, null));
		response.put("answer", new ResponseWidget("text", null, null));
		response.put("sql", new ResponseWidget("code", null, true));
		response.put("rows", new ResponseWidget("graph", "auto", null));
		response.put("row_count", new ResponseWidget("text", null, null));
		response.put("truncated", new ResponseWidget("text", null, null));
		response.put("reasoning", new ResponseWidget("text", null, null));
		return response;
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
