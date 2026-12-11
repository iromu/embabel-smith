/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The showcase surface must exercise every component of the Basic Catalog and stay valid
 * on the wire: the component types below are the catalog's full set, and the structural
 * assertions pin the bindings the interactive leg depends on. The fixture written here is
 * what the headless renderer test and the served page consume.
 */
class CatalogShowcaseTest {

	/**
	 * Every component type the Basic Catalog defines; the showcase must use all of them.
	 */
	private static final List<String> FULL_CATALOG = List.of("Text", "Image", "Icon", "Video", "AudioPlayer", "Row",
			"Column", "List", "Card", "Tabs", "Modal", "Divider", "Button", "TextField", "CheckBox", "ChoicePicker",
			"Slider", "DateTimeInput");

	private ArrayNode emit() throws IOException {
		var messages = new CatalogShowcase().messages();
		Fixtures.write("showcase", messages);
		return messages;
	}

	private static ArrayNode components(ArrayNode messages) {
		return (ArrayNode) messages.get(1).get("updateComponents").get("components");
	}

	private static List<String> types(ArrayNode components) {
		var types = new ArrayList<String>();
		components.forEach((c) -> types.add(c.get("component").asText()));
		return types;
	}

	private static JsonNode component(ArrayNode components, String id) {
		for (var component : components) {
			if (component.get("id").asText().equals(id)) {
				return component;
			}
		}
		throw new AssertionError("no component with id " + id);
	}

	@Test
	void theShowcaseExercisesEveryBasicCatalogComponent() throws IOException {
		var emitted = emit();
		assertThat(types(components(emitted))).containsAll(FULL_CATALOG);
	}

	@Test
	void theShowcaseSurfaceCarriesTheCatalogIdAndId() throws IOException {
		var emitted = emit();
		var create = emitted.get(0).get("createSurface");
		assertThat(create.get("surfaceId").asText()).isEqualTo(CatalogShowcase.SURFACE_ID);
		assertThat(create.get("catalogId").asText()).isEqualTo(A2uiEmitter.CATALOG_ID);
	}

	@Test
	void theSubmitButtonDispatchesTheEventTheFollowUpResolves() throws IOException {
		var emitted = emit();
		var button = component(components(emitted), "briefSubmit");
		assertThat(button.get("component").asText()).isEqualTo("Button");
		var event = button.get("action").get("event");
		assertThat(event.get("name").asText()).isEqualTo("submit");
		assertThat(event.get("context").get("topic").get("@path").asText()).isEqualTo("/form/topic");
	}

	@Test
	void theDataModelSeedsEveryBoundPathTheComponentsReference() throws IOException {
		var emitted = emit();
		var value = emitted.get(2).get("updateDataModel").get("value");
		assertThat(value.get("items")).hasSize(3);
		assertThat(value.get("demo").get("depth").asInt()).isEqualTo(50);
		assertThat(value.get("demo").get("format").isArray()).isTrue();
		assertThat(value.get("demo").get("check").asBoolean()).isFalse();
		assertThat(value.get("form").get("topic").asText()).isEmpty();
	}

	@Test
	void theModalTriggerIsNotAButtonSoItNeedsNoAction() throws IOException {
		var emitted = emit();
		var modal = component(components(emitted), "modalDemo");
		assertThat(modal.get("component").asText()).isEqualTo("Modal");
		var trigger = component(components(emitted), modal.get("trigger").asText());
		assertThat(trigger.get("component").asText()).isEqualTo("Text");
	}

}
