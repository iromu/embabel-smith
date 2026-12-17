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
import java.util.Locale;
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
import org.iromu.embabel.smith.specformat.model.Presentation;
import org.iromu.embabel.smith.trace.TraceRecord;

// Pure: no model call; pack data enters only through the data model, never the component graph.
public final class A2uiEmitter {

	/** The Basic Catalog's id, as the official renderers resolve it. */
	static final String CATALOG_ID = "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json";

	/**
	 * The Basic Catalog: every official renderer implements it, so an unmodified renderer
	 * presents any rendering. Code and Chart ride on top of it: the response widgets the
	 * format owns, which the surface's catalog carries a render for. The playground
	 * catalog rides on top too — the components the Q3 dashboard layout names, for which
	 * the surface's catalog now carries renders.
	 */
	static final Set<String> APPROVED_COMPONENTS = Set.of("Text", "Image", "Icon", "Video", "AudioPlayer", "Row",
			"Column", "List", "Card", "Tabs", "Modal", "Divider", "Button", "TextField", "CheckBox", "ChoicePicker",
			"Slider", "DateTimeInput", "Code", "Chart", "Grid", "Caption", "Heading", "Section", "Stat", "BarChart",
			"DataTable", "ProfileCard");

	/** The chart kinds a declaration may name; {@code auto} is inferred from the rows. */
	static final Set<String> CHART_TYPES = Set.of("bar", "line", "pie");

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
		checkResponseDeclaration(declaration, flow);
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

	// A response mapping names fields of one structured output, so it renders through the
	// detail flow and nowhere else. A run that produced no structured output is not a
	// refusal: the flow's own text or reason renders, and the widgets have nothing to
	// bind.
	private static void checkResponseDeclaration(Presentation declaration, String flow) {
		var response = declaration.response();
		if (response == null || response.isEmpty()) {
			return;
		}
		if (!"detail".equals(flow)) {
			throw new IllegalArgumentException(
					"the response mapping renders through the detail flow, not '" + flow + "'");
		}
	}

	// The mapping renders through the data model: every declared field becomes a label
	// and
	// a widget bound to /fields/<name>, so the pack's data never rides the component
	// graph.
	// The return is the component ids the root column gains, in declaration order.
	private static List<String> applyResponse(Map<String, Object> context, Presentation declaration, TraceRecord record,
			JsonNode goalOutput) {
		var response = declaration.response();
		var ids = new ArrayList<String>();
		var components = new ArrayList<Map<String, Object>>();
		var fields = new LinkedHashMap<String, Object>();
		if (response != null && !response.isEmpty() && record.success() && goalOutput != null
				&& goalOutput.isObject()) {
			for (var entry : response.entrySet()) {
				var name = entry.getKey();
				var widget = entry.getValue();
				var value = goalOutput.get(name);
				var label = responseLabel(name);
				var labelId = name + "Label";
				var widgetId = "field_" + name;
				var kind = widget.widget();
				if ("graph".equals(kind)) {
					var chart = chartShape(value, widget.kind());
					if (chart != null) {
						components.add(labelComponent(labelId, label));
						components.add(chartComponent(widgetId, "/fields/" + name, chart, label));
						fields.put(name, value);
						ids.add(labelId);
						ids.add(widgetId);
						continue;
					}
					// Nothing numeric to plot: the graph degrades to its text form.
					kind = "text";
				}
				components.add(labelComponent(labelId, label));
				if ("code".equals(kind)) {
					components
						.add(codeComponent(widgetId, "/fields/" + name, Boolean.TRUE.equals(widget.collapsible())));
				}
				else {
					components.add(boundTextComponent(widgetId, "/fields/" + name));
				}
				fields.put(name, textForm(value));
				ids.add(labelId);
				ids.add(widgetId);
			}
		}
		context.put("hasResponse", !components.isEmpty());
		context.put("responseComponents", components);
		context.put("responseData", fields);
		return ids;
	}

	// The rows' shape decides the chart: the first textual column labels the axis, the
	// numeric columns are the series, and a declared kind overrides the inference. A row
	// set with nothing numeric has no chart, and the widget degrades to its text form.
	private static ChartShape chartShape(JsonNode rows, String declaredKind) {
		if (rows == null || !rows.isArray() || rows.isEmpty() || !rows.get(0).isObject()) {
			return null;
		}
		var first = rows.get(0);
		var keys = new ArrayList<String>();
		first.fieldNames().forEachRemaining(keys::add);
		String xKey = null;
		var series = new ArrayList<String>();
		for (var key : keys) {
			var value = first.get(key);
			if (value.isNumber()) {
				series.add(key);
			}
			else if (xKey == null && value.isTextual()) {
				xKey = key;
			}
		}
		if (series.isEmpty()) {
			return null;
		}
		if (xKey == null) {
			xKey = keys.get(0);
		}
		String kind;
		if (CHART_TYPES.contains(declaredKind)) {
			kind = declaredKind;
		}
		else if (temporal(rows, xKey)) {
			kind = "line";
		}
		else if (series.size() == 1 && rows.size() <= 12) {
			kind = "pie";
		}
		else {
			kind = "bar";
		}
		return new ChartShape(kind, xKey, List.copyOf(series));
	}

	// The label column reads as a timeline when it is named like one or carries an
	// ISO-style date or timestamp; a date prefix matches whatever suffix follows.
	private static boolean temporal(JsonNode rows, String xKey) {
		var key = xKey.toLowerCase(Locale.ROOT);
		if (key.contains("date") || key.contains("time") || key.contains("month") || key.contains("year")
				|| key.equals("day") || key.equals("ts")) {
			return true;
		}
		var value = rows.get(0).get(xKey);
		return value != null && value.isTextual() && value.asText().matches("\\d{4}-\\d{2}-\\d{2}.*");
	}

	// A value node reads as itself; a structured one reads as its JSON, never its class's
	// toString.
	private static String textForm(JsonNode value) {
		if (value == null || value.isNull()) {
			return "";
		}
		return value.isValueNode() ? value.asText() : jsonText(value);
	}

	private static String jsonText(JsonNode node) {
		try {
			return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(node);
		}
		catch (JsonProcessingException ex) {
			throw new IllegalStateException("the field value could not be rendered as JSON", ex);
		}
	}

	// A response label reads the field name: underscores become spaces and the first
	// letter caps, so row_count reads "Row count".
	private static String responseLabel(String name) {
		var spaced = name.replace('_', ' ');
		if (spaced.isEmpty()) {
			return spaced;
		}
		return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
	}

	private static Map<String, Object> labelComponent(String id, String label) {
		var component = new LinkedHashMap<String, Object>();
		component.put("id", id);
		component.put("component", "Text");
		component.put("text", label);
		return component;
	}

	private static Map<String, Object> boundTextComponent(String id, String path) {
		var component = new LinkedHashMap<String, Object>();
		component.put("id", id);
		component.put("component", "Text");
		component.put("text", binding(path));
		return component;
	}

	private static Map<String, Object> codeComponent(String id, String path, boolean collapsible) {
		var component = new LinkedHashMap<String, Object>();
		component.put("id", id);
		component.put("component", "Code");
		component.put("text", binding(path));
		component.put("collapsible", collapsible);
		return component;
	}

	private static Map<String, Object> chartComponent(String id, String path, ChartShape chart, String title) {
		var component = new LinkedHashMap<String, Object>();
		component.put("id", id);
		component.put("component", "Chart");
		component.put("chartType", chart.kind());
		component.put("title", title);
		component.put("data", binding(path));
		component.put("xKey", chart.xKey());
		component.put("series", chart.series());
		return component;
	}

	private static Map<String, Object> binding(String path) {
		return new LinkedHashMap<>(Map.of("@path", path));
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
				var responseIds = applyResponse(context, declaration, record, goalOutput);
				context.put("rootChildren", runRootChildren(record, responseIds));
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

	// The response widgets replace the output section: the fields are the output,
	// rendered.
	private static List<String> runRootChildren(TraceRecord record, List<String> responseIds) {
		var children = new ArrayList<String>(
				List.of("goalLabel", "goal", "inputLabel", "input", "stepsLabel", "steps"));
		if (responseIds.isEmpty()) {
			children.addAll(List.of("outputLabel", "output"));
		}
		else {
			children.addAll(responseIds);
		}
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

	// What a graph widget renders: the chart kind, the label column and the numeric ones.
	private record ChartShape(String kind, String xKey, List<String> series) {
	}

}
