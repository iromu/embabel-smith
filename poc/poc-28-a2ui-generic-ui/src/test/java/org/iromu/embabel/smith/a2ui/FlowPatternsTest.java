/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.iromu.embabel.smith.common.trace.TraceRecord;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The fixed flow patterns the design names, exercised from a trace fixture with no
 * pack-specific code: the emitter branches only on the flow name, and the pack's data
 * enters through the data model. The structural assertions here pin the wire shape; the
 * headless renderer test then proves each flow presents its content and records how it
 * actually looks.
 */
class FlowPatternsTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	static TraceRecord record(String runId) {
		return new TraceRecord(runId, Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs/explainer", null, null),
				new TraceRecord.PackRef("explainer", "hash-explainer"), "explainerComplete", "input", "GOAP",
				"standard", List.of(new TraceRecord.StepRecord("writeExplainer", "completed", 10L, "wrote")), true,
				null, "excerpt");
	}

	private static JsonNode component(JsonNode components, String id) {
		for (var component : components) {
			if (component.get("id").asText().equals(id)) {
				return component;
			}
		}
		throw new AssertionError("no component with id " + id);
	}

	@Nested
	class ListFlow {

		private ArrayNode emit() {
			var presentation = new Presentation("list", Map.of("title", "Title", "body", "Body"));
			var goalOutput = MAPPER.createArrayNode()
				.add(MAPPER.createObjectNode().put("title", "First").put("body", "First body"))
				.add(MAPPER.createObjectNode().put("title", "Second").put("body", "Second body"));
			return new A2uiEmitter().emit(record("run-list"), presentation, goalOutput);
		}

		@Test
		void theListFlowBindsOneTemplateToTheGoalOutputArray() throws IOException {
			var emitted = emit();
			Fixtures.write("emitted-list", emitted);
			var components = emitted.get(1).get("updateComponents").get("components");
			var list = component(components, "itemsList");
			assertThat(list.get("component").asText()).isEqualTo("List");
			assertThat(list.get("children").get("path").asText()).isEqualTo("/items");
			assertThat(list.get("children").get("componentId").asText()).isEqualTo("itemRow");
			var dataModel = emitted.get(2).get("updateDataModel").get("value");
			assertThat(dataModel.get("items")).hasSize(2);
		}

		@Test
		void theListFlowRefusesAGoalOutputThatIsNotAnArray() {
			var presentation = new Presentation("list", Map.of("title", "Title"));
			assertThatThrownBy(
					() -> new A2uiEmitter().emit(record("run-list"), presentation, MAPPER.createObjectNode()))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("array");
		}

	}

	@Nested
	class FormFlow {

		private ArrayNode emit() {
			var presentation = new Presentation("form", Map.of("topic", "Topic"));
			return new A2uiEmitter().emit(record("run-form"), presentation, null);
		}

		@Test
		void theFormFlowRendersAFieldPerBindingWithALocalRequiredCheck() throws IOException {
			var emitted = emit();
			Fixtures.write("emitted-form", emitted);
			var components = emitted.get(1).get("updateComponents").get("components");
			var field = component(components, "field_topic");
			assertThat(field.get("component").asText()).isEqualTo("TextField");
			assertThat(field.get("label").asText()).isEqualTo("Topic");
			assertThat(field.get("value").get("@path").asText()).isEqualTo("/form/topic");
			var checks = field.get("@checks");
			assertThat(checks).hasSize(1);
			assertThat(checks.get(0).get("condition").get("@call").asText()).isEqualTo("required");
		}

		@Test
		void theSubmitButtonDispatchesAnEventCarryingTheFieldValues() {
			var components = emit().get(1).get("updateComponents").get("components");
			var button = component(components, "submit");
			assertThat(button.get("component").asText()).isEqualTo("Button");
			var event = button.get("action").get("event");
			assertThat(event.get("name").asText()).isEqualTo("submit");
			assertThat(event.get("context").get("topic").get("@path").asText()).isEqualTo("/form/topic");
		}

	}

}
