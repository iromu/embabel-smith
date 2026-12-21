/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.iromu.embabel.smith.runtime.a2ui.A2uiEmitter;
import org.iromu.embabel.smith.specformat.model.Presentation;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The POC emitter shares this class's fully-qualified name, so its renderings are frozen
 * fixtures, not a live comparison.
 */
class ShippedSurfaceMatchesThePocResultTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	// The fixed inputs, identical to the ones the frozen fixtures were generated from.
	private static final Map<String, String> BINDINGS = Map.of("topic", "BriefRequest", "audience", "BriefRequest");

	private static final TraceRecord RECORD = new TraceRecord("run-parity", Instant.parse("2026-12-05T00:00:00Z"),
			new TraceRecord.SourceRef("folder:agent-specs/topic-brief", null, null),
			new TraceRecord.PackRef("topic-brief", "hash-topic-brief"), "topicBriefProduced", "quantum computing",
			"GOAP", "HIGH", List.of(new TraceRecord.StepRecord("writeBrief", "completed", 10L, "the brief")), true,
			null, "the brief");

	private static final Presentation DETAIL = new Presentation("detail", Map.of());

	private static final Presentation LIST = new Presentation("list", BINDINGS);

	private static final Presentation FORM = new Presentation("form", BINDINGS);

	@Test
	void theDetailFlowDiffersFromThePocOnlyByTheDurationAdditions() throws Exception {
		var poc = fixture("detail");
		var product = new A2uiEmitter().emit(RECORD, DETAIL, MAPPER.valueToTree("the brief"));

		// The surface message is identical.
		assertThat(text(product.get(0))).isEqualTo(text(poc.get(0)));

		// The product carries a step-duration text and the step row names it as a
		// child; the fixture carries neither. Remove exactly those from the product and
		// the component graph is byte-identical to the POC's.
		var productComponents = product.get(1).get("updateComponents").get("components");
		var pocComponents = poc.get(1).get("updateComponents").get("components");
		assertThat(componentIds(productComponents)).contains("stepDuration");
		assertThat(componentIds(pocComponents)).doesNotContain("stepDuration");
		var stripped = (ObjectNode) product.get(1).deepCopy();
		var kept = ((ObjectNode) stripped.get("updateComponents")).putArray("components");
		for (var component : productComponents) {
			if ("stepDuration".equals(component.get("id").asText())) {
				continue;
			}
			if ("step".equals(component.get("id").asText())) {
				var copy = component.deepCopy();
				((ArrayNode) copy.get("children")).removeIf((child) -> "stepDuration".equals(child.asText()));
				kept.add(copy);
			}
			else {
				kept.add(component.deepCopy());
			}
		}
		assertThat(text(stripped)).isEqualTo(text(poc.get(1)));

		// Every step entry carries the duration the fixture's entries lack; remove it
		// and the data model is byte-identical.
		var productSteps = product.get(2).get("updateDataModel").get("value").get("steps");
		var pocSteps = poc.get(2).get("updateDataModel").get("value").get("steps");
		assertThat(productSteps.get(0).has("durationMs")).isTrue();
		assertThat(pocSteps.get(0).has("durationMs")).isFalse();
		var strippedModel = product.get(2).deepCopy();
		for (var step : strippedModel.get("updateDataModel").get("value").get("steps")) {
			((ObjectNode) step).remove("durationMs");
		}
		assertThat(text(strippedModel)).isEqualTo(text(poc.get(2)));
	}

	@Test
	void theListFlowIsByteIdenticalToThePocResult() throws Exception {
		var poc = fixture("list");
		var listOutput = MAPPER.createArrayNode();
		listOutput.addObject().put("topic", "quantum computing").put("audience", "engineers");
		listOutput.addObject().put("topic", "relativity").put("audience", "students");
		var product = new A2uiEmitter().emit(RECORD, LIST, listOutput);

		// The list flow gained nothing and lost nothing: every message, byte for byte.
		assertThat(product).hasSize(poc.size());
		for (int i = 0; i < poc.size(); i++) {
			assertThat(text(product.get(i))).isEqualTo(text(poc.get(i)));
		}
	}

	@Test
	void theFormFlowDiffersFromThePocOnlyByTheLabelGatingAndChecksKeySpelling() throws Exception {
		var poc = fixture("form");
		var product = new A2uiEmitter().emit(RECORD, FORM, null);

		// The surface message is identical.
		assertThat(text(product.get(0))).isEqualTo(text(poc.get(0)));

		// The product labels each field from the binding name's capitalised form; the
		// POC labelled from the binding's type value, and the field's message follows
		// the label. The product spells the checks key per the v1.0 spec (`checks`);
		// the frozen POC rendering predates that fix and carries `@checks`. Put the
		// POC's label and message back on the product's fields, rename the product's
		// checks key to the POC's spelling, drop the button's checks the POC never
		// carried, and the component graph is byte-identical.
		var pocComponents = poc.get(1).get("updateComponents").get("components");
		var stripped = (ObjectNode) product.get(1).deepCopy();
		for (var component : stripped.get("updateComponents").get("components")) {
			var id = component.get("id").asText();
			if ("TextField".equals(component.get("component").asText())) {
				var pocField = componentById(pocComponents, id);
				var binding = id.substring("field_".length());
				assertThat(component.get("label").asText())
					.isEqualTo(Character.toUpperCase(binding.charAt(0)) + binding.substring(1));
				assertThat(pocField.get("label").asText()).isEqualTo("BriefRequest");
				((ObjectNode) component).put("label", pocField.get("label").asText());
				var pocMessage = pocField.get("@checks").get(0).get("message").asText();
				((ObjectNode) ((ObjectNode) component.get("checks").get(0))).put("message", pocMessage);
				((ObjectNode) component).set("@checks", ((ObjectNode) component).remove("checks"));
			}
			if ("submit".equals(id)) {
				assertThat(component.has("checks")).isTrue();
				assertThat(componentById(pocComponents, "submit").has("@checks")).isFalse();
				((ObjectNode) component).remove("checks");
			}
		}
		assertThat(text(stripped)).isEqualTo(text(poc.get(1)));

		// The data model is identical.
		assertThat(text(product.get(2))).isEqualTo(text(poc.get(2)));
	}

	private static JsonNode fixture(String flow) throws IOException {
		var resource = ShippedSurfaceMatchesThePocResultTest.class
			.getResourceAsStream("/poc-parity/emitted-" + flow + ".json");
		assertThat(resource).as("the frozen POC rendering for the %s flow", flow).isNotNull();
		try (InputStream stream = resource) {
			return MAPPER.readTree(stream.readAllBytes());
		}
	}

	private static List<String> componentIds(JsonNode components) {
		var ids = new ArrayList<String>();
		components.forEach((component) -> ids.add(component.get("id").asText()));
		return ids;
	}

	private static JsonNode componentById(JsonNode components, String id) {
		for (var component : components) {
			if (component.get("id").asText().equals(id)) {
				return component;
			}
		}
		throw new AssertionError("no component with id " + id);
	}

	private static String text(JsonNode node) throws Exception {
		return MAPPER.writeValueAsString(node);
	}

}
