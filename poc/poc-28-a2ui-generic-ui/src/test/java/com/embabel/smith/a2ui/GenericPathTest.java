/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.embabel.smith.common.io.AgentSpecReader;
import com.embabel.smith.common.model.AgentSpec;
import com.embabel.smith.common.trace.TraceRecord;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Two real packs from {@code agent-specs/} rendered through one code path. The render
 * call takes only the trace record and the declaration — the pack never enters it — and
 * the two packs have different shapes (explainer runs two steps, arithmetic one), so any
 * per-pack branch would show up as a difference between the two renderings.
 *
 * <p>
 * The absence check is that the wire messages carry no pack provenance — no content hash,
 * no source URI. An absence check that cannot fail is worth nothing, so the control case
 * injects the provenance into a rendering and shows the same check trips on it.
 */
class GenericPathTest {

	private static final Path CATALOG = Path.of("..", "..", "agent-specs");

	private static final Presentation DETAIL = new Presentation("detail", Map.of());

	private static AgentSpec explainer;

	private static AgentSpec arithmetic;

	@BeforeAll
	static void readTheRealPacks() throws IOException {
		var reader = new AgentSpecReader();
		explainer = reader.read(CATALOG.resolve("explainer"));
		arithmetic = reader.read(CATALOG.resolve("arithmetic"));
		assertThat(explainer.name()).isEqualTo("explainer");
		assertThat(arithmetic.name()).isEqualTo("arithmetic");
	}

	static TraceRecord recordFor(AgentSpec pack, String runId) {
		var steps = new ArrayList<TraceRecord.StepRecord>();
		for (var step : pack.steps()) {
			steps.add(new TraceRecord.StepRecord(step.name(), "completed", 10L, "ran " + step.name()));
		}
		return new TraceRecord(runId, Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs/" + pack.name(), null, null),
				new TraceRecord.PackRef(pack.name(), "hash-" + pack.name()), pack.goal().name(), "input", "GOAP",
				"standard", steps, true, null, "The output of " + pack.goal().name());
	}

	private static ArrayNode render(TraceRecord record) {
		return new A2uiEmitter().emit(record, DETAIL, null);
	}

	@Nested
	class OneCodePath {

		@Test
		void bothPacksRenderThroughTheSameCall() throws IOException {
			var explainerMessages = render(recordFor(explainer, "run-explainer"));
			var arithmeticMessages = render(recordFor(arithmetic, "run-arithmetic"));
			Fixtures.write("emitted-explainer", explainerMessages);
			Fixtures.write("emitted-arithmetic", arithmeticMessages);
			assertThat(explainerMessages).hasSize(3);
			assertThat(arithmeticMessages).hasSize(3);
		}

		@Test
		void theComponentGraphIsAFunctionOfTheFlowNotOfThePack() {
			var explainerGraph = graphOf(render(recordFor(explainer, "run-explainer")));
			var arithmeticGraph = graphOf(render(recordFor(arithmetic, "run-arithmetic")));
			assertThat(explainerGraph).as("the graph differs only where the pack's data differs")
				.isEqualTo(arithmeticGraph);
		}

	}

	@Nested
	class ProvenanceAbsence {

		private static final String EXPLAINER_HASH = "hash-explainer";

		private static final String SOURCE_URI = "folder:agent-specs/explainer";

		private static void assertNoProvenance(ArrayNode messages) {
			var json = messages.toString();
			assertThat(json).doesNotContain(EXPLAINER_HASH);
			assertThat(json).doesNotContain(SOURCE_URI);
		}

		@Test
		void theRenderingsCarryNoPackProvenance() {
			assertNoProvenance(render(recordFor(explainer, "run-explainer")));
			assertNoProvenance(render(recordFor(arithmetic, "run-arithmetic")));
		}

		@Test
		void theAbsenceCheckTripsWhenProvenanceLeaksIntoTheRendering() {
			var leaked = render(recordFor(explainer, "run-explainer"));
			// The control: what a per-pack branch would produce — the pack's identity in
			// the
			// wire messages. The same check must fail on it, or the check proves nothing.
			var components = (ArrayNode) leaked.get(1).get("updateComponents").get("components");
			components.insert(0, JsonNodeFactory.instance.textNode(EXPLAINER_HASH));
			assertThatThrownBy(() -> assertNoProvenance(leaked)).isInstanceOf(AssertionError.class);
		}

	}

	/**
	 * The component graph with the data model and the surface id stripped: ids, component
	 * types and binding structure only. Two packs rendered through one flow must agree on
	 * all of it; only the data model may differ.
	 */
	private static List<Object> graphOf(ArrayNode messages) {
		var graph = new ArrayList<Object>();
		for (var component : messages.get(1).get("updateComponents").get("components")) {
			var shape = new ArrayList<Object>();
			shape.add(component.get("id").asText());
			shape.add(component.get("component").asText());
			if (component.has("children")) {
				shape.add(component.get("children").toString());
			}
			if (component.has("child")) {
				shape.add(component.get("child").asText());
			}
			if (component.has("text")) {
				shape.add(component.get("text").toString());
			}
			graph.add(shape.toString());
		}
		return graph;
	}

}
