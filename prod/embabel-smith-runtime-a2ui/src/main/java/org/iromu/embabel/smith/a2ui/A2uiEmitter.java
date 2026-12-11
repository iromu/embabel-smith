/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.hubspot.jinjava.Jinjava;
import com.hubspot.jinjava.JinjavaConfig;
import com.hubspot.jinjava.interpret.JinjavaInterpreter;
import com.hubspot.jinjava.lib.filter.Filter;
import com.hubspot.jinjava.loader.ClasspathResourceLocator;
import org.iromu.embabel.smith.common.model.Presentation;
import org.iromu.embabel.smith.common.trace.TraceRecord;

// Pure: no model call; pack data enters only through the data model, never the component graph.
public final class A2uiEmitter {

	/** The Basic Catalog's id, as the official renderers resolve it. */
	static final String CATALOG_ID = "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json";

	/**
	 * The Basic Catalog: every official renderer implements it, so an unmodified renderer
	 * presents any rendering.
	 */
	static final Set<String> APPROVED_COMPONENTS = Set.of("Text", "Image", "Icon", "Video", "AudioPlayer", "Row",
			"Column", "List", "Card", "Tabs", "Modal", "Divider", "Button", "TextField", "CheckBox", "ChoicePicker",
			"Slider", "DateTimeInput");

	/** The flows the surface renders; every other flow the format owns is refused. */
	static final Set<String> RENDERED_FLOWS = Set.of("detail", "list", "compare", "form", "timeline");

	/**
	 * The presentation a pack that declares nothing renders through: the surface's own
	 * default.
	 */
	static final Presentation DEFAULT_PRESENTATION = new Presentation("detail", Map.of());

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static final Jinjava JINJA = jinja();

	public ArrayNode emit(TraceRecord record, Presentation presentation, JsonNode goalOutput) {
		var declaration = (presentation != null) ? presentation : DEFAULT_PRESENTATION;
		var flow = declaration.flow();
		if (!RENDERED_FLOWS.contains(flow)) {
			throw new IllegalArgumentException(
					"flow '" + flow + "' is owned by the format but the surface does not render it yet");
		}
		if (("list".equals(flow) || "compare".equals(flow)) && (goalOutput == null || !goalOutput.isArray())) {
			throw new IllegalArgumentException("the " + flow + " flow needs the goal output to be an array");
		}
		var rendered = renderTemplate(flow, context(flow, record, declaration, goalOutput));
		try {
			var messages = (ArrayNode) MAPPER.readTree(rendered);
			assertComponentsApproved(messages);
			return messages;
		}
		catch (JsonProcessingException ex) {
			throw new IllegalStateException("the " + flow + " flow template did not render valid JSON", ex);
		}
	}

	// Called on the emitter's own output; the tests feed it a hand-written array to prove
	// the check is not vacuous.
	static void assertComponentsApproved(ArrayNode messages) {
		for (var message : messages) {
			var update = message.get("updateComponents");
			if (update == null) {
				continue;
			}
			for (var component : update.get("components")) {
				var name = component.get("component").asText();
				if (!APPROVED_COMPONENTS.contains(name)) {
					throw new IllegalArgumentException("component '" + name + "' is outside the approved catalog");
				}
			}
		}
	}

	// The binding's value names a type, not a label, so the label comes from the binding
	// name.
	private static String labelFor(String binding) {
		if (binding.isEmpty()) {
			return binding;
		}
		return Character.toUpperCase(binding.charAt(0)) + binding.substring(1);
	}

	private static String renderTemplate(String flow, Map<String, Object> context) {
		var path = "a2ui/flows/" + flow + ".jinja";
		try (var stream = A2uiEmitter.class.getClassLoader().getResourceAsStream(path)) {
			return JINJA.render(new String(stream.readAllBytes(), StandardCharsets.UTF_8), context);
		}
		catch (IOException ex) {
			throw new IllegalStateException("the " + flow + " flow template could not be read", ex);
		}
	}

	private static Map<String, Object> context(String flow, TraceRecord record, Presentation declaration,
			JsonNode goalOutput) {
		var context = new LinkedHashMap<String, Object>();
		context.put("catalogId", CATALOG_ID);
		context.put("surfaceId", "form".equals(flow) ? "form-surface" : record.runId());
		context.put("goal", record.goal());
		context.put("input", (record.input() != null) ? record.input() : "");
		context.put("success", record.success());
		context.put("error", record.error());
		var output = (goalOutput != null && goalOutput.isTextual()) ? goalOutput.asText() : record.outputExcerpt();
		context.put("output", (output != null) ? output : "");
		context.put("goalOutput", goalOutput);
		context.put("itemCount", (goalOutput != null && goalOutput.isArray()) ? goalOutput.size() : 0);
		var fields = declaration.bindings().keySet().stream().sorted().toList();
		context.put("fields", fields);
		context.put("labeledFields", fields.stream().map((f) -> Map.of("name", f, "label", labelFor(f))).toList());
		switch (flow) {
			case "detail", "timeline" -> {
				context.put("rootChildren", runRootChildren(record));
				context.put("steps",
						record.steps().stream().map((step) -> stepContext(step, "timeline".equals(flow))).toList());
			}
			case "list" -> context.put("itemRowChildren", fields.stream().map((f) -> "field_" + f).toList());
			case "compare" -> compareContext(context, fields, goalOutput);
			case "form" -> {
				var rootChildren = new ArrayList<String>();
				fields.forEach((f) -> rootChildren.add("field_" + f));
				rootChildren.add("submit");
				context.put("rootChildren", rootChildren);
			}
		}
		return context;
	}

	private static List<String> runRootChildren(TraceRecord record) {
		var children = new ArrayList<String>(
				List.of("goalLabel", "goal", "inputLabel", "input", "stepsLabel", "steps", "outputLabel", "output"));
		if (!record.success()) {
			children.addAll(List.of("reasonLabel", "reason"));
		}
		return children;
	}

	private static Map<String, Object> stepContext(TraceRecord.StepRecord step, boolean withExcerpt) {
		var entry = new LinkedHashMap<String, Object>();
		entry.put("name", step.name());
		entry.put("status", step.status());
		entry.put("durationMs", step.durationMs());
		if (withExcerpt) {
			entry.put("outputExcerpt", step.outputExcerpt());
		}
		return entry;
	}

	private static void compareContext(Map<String, Object> context, List<String> fields, JsonNode goalOutput) {
		var itemCount = (goalOutput != null && goalOutput.isArray()) ? goalOutput.size() : 0;
		var rootChildren = new ArrayList<String>(List.of("headerRow"));
		fields.forEach((f) -> rootChildren.add("row_" + f));
		context.put("rootChildren", rootChildren);
		var headerChildren = new ArrayList<String>(List.of("fieldHeader"));
		var itemNumbers = new ArrayList<Integer>();
		for (var i = 1; i <= itemCount; i++) {
			headerChildren.add("itemHeader_" + i);
			itemNumbers.add(i);
		}
		context.put("headerChildren", headerChildren);
		context.put("itemNumbers", itemNumbers);
		context.put("compareRows", fields.stream().map((f) -> {
			var rowChildren = new ArrayList<String>(List.of("label_" + f));
			for (var i = 1; i <= itemCount; i++) {
				rowChildren.add("cell_" + f + "_" + i);
			}
			return Map.of("name", f, "label", labelFor(f), "rowChildren", rowChildren);
		}).toList());
	}

	private static Jinjava jinja() {
		var config = JinjavaConfig.newBuilder().withFailOnUnknownTokens(true).build();
		var jinjava = new Jinjava(config);
		jinjava.setResourceLocator(new ClasspathResourceLocator());
		// Every dynamic value goes through this filter, so a template renders a string,
		// number or node exactly as the mapper would serialize it; structural JSON stays
		// plain template text.
		jinjava.registerFilter(new Filter() {

			/** The filter's name in a template expression. */
			@Override
			public String getName() {
				return "json";
			}

			/** Serializes the value with the emitter's mapper. */
			@Override
			public Object filter(Object bean, JinjavaInterpreter interpreter, String... args) {
				try {
					return MAPPER.writeValueAsString(bean);
				}
				catch (JsonProcessingException ex) {
					throw new IllegalStateException("value could not be rendered as JSON", ex);
				}
			}
		});
		return jinjava;
	}

}
