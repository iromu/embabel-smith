/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.embabel.smith.common.model.Presentation;
import com.embabel.smith.common.trace.TraceRecord;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.hubspot.jinjava.Jinjava;
import com.hubspot.jinjava.JinjavaConfig;
import com.hubspot.jinjava.interpret.JinjavaInterpreter;
import com.hubspot.jinjava.lib.filter.Filter;
import com.hubspot.jinjava.loader.ClasspathResourceLocator;

/**
 * The emitter: a pure function of the trace record, the presentation declaration and the
 * goal output that composes A2UI v1.0 wire messages. No model call, no pack-specific
 * branch — the flow name selects one of the fixed patterns, and the pack's data enters
 * only through the data model, never through the component graph. The composition itself
 * lives in the Jinja templates under {@code a2ui/flows}: the emitter gathers the run's
 * data into a context and the flow template renders the messages.
 *
 * <p>
 * A pack that declares nothing renders through the surface's own default — the
 * {@code detail} flow — which presents the goal, the executed steps with their status and
 * duration, and the goal output. A declaring pack picks one of the five flows it renders
 * — {@code detail}, {@code list}, {@code compare}, {@code form} and {@code timeline}: POC
 * 28 proved the pattern shapes of detail, list and form against real traces, and compare
 * and timeline complete the set the design named. The declaration's {@code bindings} map
 * a binding name to the pack-declared type the flow presents; a form renders one text
 * field per binding, labelled from the binding name, since the binding's value names a
 * type rather than a label.
 *
 * <p>
 * Every component the emitter names is checked against the closed Basic Catalog before
 * the messages are returned, so a rendering can never reach a renderer with a component
 * outside the approved set. A run that did not succeed renders its reason — the block or
 * failure message the trace carries — instead of an empty result, so a blocked run states
 * why it was blocked.
 *
 * @author Ivan Rodriguez
 */
public final class A2uiEmitter {

	/** The Basic Catalog's id, as the official renderers resolve it. */
	static final String CATALOG_ID = "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json";

	/**
	 * The closed component set: every component of the A2UI Basic Catalog, which is what
	 * every official renderer implements. A rendering is built from this set alone, so an
	 * unmodified generic renderer presents it without interface code written for the
	 * pack.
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

	/**
	 * Composes the wire messages for one run. A {@code null} declaration renders the
	 * surface's default, {@code detail}; a declaration selects one of the rendered flows.
	 * The result is checked against the approved component set before it is returned.
	 * @param record the run's trace record
	 * @param presentation the pack's presentation declaration, or {@code null} for the
	 * surface's default
	 * @param goalOutput the run's goal output, or {@code null} when the run produced none
	 * @return the createSurface, updateComponents and updateDataModel messages, in order
	 */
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

	/**
	 * Refuses a message array that names a component outside the approved catalog. The
	 * emitter calls this on its own output, so a rendering can never carry an unapproved
	 * component; the test control feeds it a hand-written array to prove the check is not
	 * vacuous.
	 * @param messages the wire messages to check
	 */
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

	/**
	 * The label a form field wears. The declaration's binding value names the
	 * pack-declared type the field presents, not a label, so the label is derived from
	 * the binding name — the field's own identity — with its first letter capitalised.
	 * @param binding the binding name the field presents
	 * @return the field's display label
	 */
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
