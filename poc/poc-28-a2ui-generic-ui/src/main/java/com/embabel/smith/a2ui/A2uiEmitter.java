/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import com.embabel.smith.common.trace.TraceRecord;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * The emitter: a pure function of the trace record, the presentation declaration and the
 * goal output that composes A2UI v1.0 wire messages. No model call, no pack-specific
 * branch — the flow name selects one of the fixed patterns, and the pack's data enters
 * only through the data model, never through the component graph.
 *
 * <p>
 * The declaration's {@code bindings} map a field name to its display label. {@code list}
 * reads the goal output as an array of objects and shows one row per binding;
 * {@code form} renders one text field per binding plus a submit button. Fields render in
 * binding-name order so a given input always produces the same bytes.
 *
 * <p>
 * A run that did not succeed renders its reason — the block or failure message the trace
 * carries — instead of an empty result, so a blocked run states why it was blocked.
 *
 * @author Ivan Rodriguez
 */
public final class A2uiEmitter {

	/** The Basic Catalog's id, as the official renderers resolve it. */
	static final String CATALOG_ID = "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json";

	/**
	 * The goal a submitted form starts. A submission begins a run; it never resumes one.
	 */
	static final String FOLLOW_UP_GOAL = "topicBriefProduced";

	private static final ObjectMapper MAPPER = new ObjectMapper();

	public ArrayNode emit(TraceRecord record, Presentation presentation, JsonNode goalOutput) {
		var messages = MAPPER.createArrayNode();
		switch (presentation.flow()) {
			case "detail" -> emitDetail(messages, record, goalOutput);
			case "list" -> emitList(messages, record, presentation, goalOutput);
			case "form" -> emitForm(messages, presentation);
			default -> throw new IllegalArgumentException("unknown flow: " + presentation.flow());
		}
		return messages;
	}

	/**
	 * Resolves a dispatched action into the run it starts. The action's resolved context
	 * becomes that run's input and the goal travels unchanged — the shape a host would
	 * hand a run service.
	 * @param actionName the dispatched action's name
	 * @param resolvedContext the action's context with every binding already resolved to
	 * a value
	 * @return the run to start, or empty when the action is not this surface's submission
	 */
	public Optional<FollowUpRun> followUpFrom(String actionName, Map<String, String> resolvedContext) {
		if (!"submit".equals(actionName)) {
			return Optional.empty();
		}
		var ordered = resolvedContext.entrySet()
			.stream()
			.sorted(Map.Entry.comparingByKey())
			.map((e) -> e.getKey() + ": " + e.getValue())
			.collect(Collectors.joining("\n"));
		return Optional.of(new FollowUpRun(FOLLOW_UP_GOAL, ordered));
	}

	private void emitDetail(ArrayNode messages, TraceRecord record, JsonNode goalOutput) {
		var surfaceId = record.runId();
		messages.add(createSurface(surfaceId));
		messages.add(updateComponents(surfaceId, record));
		messages.add(updateDataModel(surfaceId, record, goalOutput));
	}

	private void emitList(ArrayNode messages, TraceRecord record, Presentation presentation, JsonNode goalOutput) {
		if (goalOutput == null || !goalOutput.isArray()) {
			throw new IllegalArgumentException("the list flow needs the goal output to be an array");
		}
		var surfaceId = record.runId();
		var fields = presentation.bindings().keySet().stream().sorted().toList();
		messages.add(createSurface(surfaceId));
		messages.add(listComponents(surfaceId, fields));
		messages.add(listDataModel(surfaceId, goalOutput));
	}

	private void emitForm(ArrayNode messages, Presentation presentation) {
		var surfaceId = "form-surface";
		var fields = presentation.bindings().keySet().stream().sorted().toList();
		messages.add(createSurface(surfaceId));
		messages.add(formComponents(surfaceId, fields, presentation.bindings()));
		messages.add(formDataModel(surfaceId, fields));
	}

	private ObjectNode createSurface(String surfaceId) {
		var message = MAPPER.createObjectNode();
		message.put("version", "1.0");
		var create = message.putObject("createSurface");
		create.put("surfaceId", surfaceId);
		create.put("catalogId", CATALOG_ID);
		return message;
	}

	private ObjectNode updateComponents(String surfaceId, TraceRecord record) {
		var message = MAPPER.createObjectNode();
		message.put("version", "1.0");
		var update = message.putObject("updateComponents");
		update.put("surfaceId", surfaceId);
		var rootChildren = new java.util.ArrayList<String>(
				List.of("goalLabel", "goal", "inputLabel", "input", "stepsLabel", "steps", "outputLabel", "output"));
		if (!record.success()) {
			rootChildren.addAll(List.of("reasonLabel", "reason"));
		}
		var components = update.putArray("components");
		components.add(column("root", rootChildren));
		components.add(text("goalLabel", "Goal"));
		components.add(boundText("goal", "/goal"));
		components.add(text("inputLabel", "Asked for"));
		components.add(boundText("input", "/input"));
		components.add(text("stepsLabel", "Steps"));
		components.add(list("steps", "/steps", "step"));
		components.add(row("step", List.of("stepName", "stepStatus")));
		components.add(boundText("stepName", "name"));
		components.add(boundText("stepStatus", "status"));
		components.add(text("outputLabel", "Output"));
		components.add(boundText("output", "/output"));
		if (!record.success()) {
			components.add(text("reasonLabel", "Result"));
			components.add(boundText("reason", "/error"));
		}
		return message;
	}

	private ObjectNode updateDataModel(String surfaceId, TraceRecord record, JsonNode goalOutput) {
		var message = MAPPER.createObjectNode();
		message.put("version", "1.0");
		var update = message.putObject("updateDataModel");
		update.put("surfaceId", surfaceId);
		var value = update.putObject("value");
		value.put("goal", record.goal());
		value.put("input", (record.input() != null) ? record.input() : "");
		var steps = value.putArray("steps");
		for (var step : record.steps()) {
			var entry = steps.addObject();
			entry.put("name", step.name());
			entry.put("status", step.status());
		}
		var output = (goalOutput != null && goalOutput.isTextual()) ? goalOutput.asText() : record.outputExcerpt();
		value.put("output", (output != null) ? output : "");
		if (!record.success()) {
			value.put("error", record.error());
		}
		return message;
	}

	private ObjectNode listComponents(String surfaceId, List<String> fields) {
		var message = MAPPER.createObjectNode();
		message.put("version", "1.0");
		var update = message.putObject("updateComponents");
		update.put("surfaceId", surfaceId);
		var components = update.putArray("components");
		components.add(column("root", List.of("itemsList")));
		components.add(list("itemsList", "/items", "itemRow"));
		var rowChildren = fields.stream().map((f) -> "field_" + f).toList();
		components.add(row("itemRow", rowChildren));
		for (var field : fields) {
			components.add(boundText("field_" + field, field));
		}
		return message;
	}

	private ObjectNode listDataModel(String surfaceId, JsonNode items) {
		var message = MAPPER.createObjectNode();
		message.put("version", "1.0");
		var update = message.putObject("updateDataModel");
		update.put("surfaceId", surfaceId);
		var value = update.putObject("value");
		value.set("items", items);
		return message;
	}

	private ObjectNode formComponents(String surfaceId, List<String> fields, Map<String, String> labels) {
		var message = MAPPER.createObjectNode();
		message.put("version", "1.0");
		var update = message.putObject("updateComponents");
		update.put("surfaceId", surfaceId);
		var components = update.putArray("components");
		var rootChildren = new java.util.ArrayList<String>();
		fields.forEach((f) -> rootChildren.add("field_" + f));
		rootChildren.add("submit");
		components.add(column("root", rootChildren));
		for (var field : fields) {
			components.add(textField("field_" + field, labels.get(field), field));
		}
		components.add(submitButton(fields));
		components.add(text("submitLabel", "Submit"));
		return message;
	}

	private ObjectNode formDataModel(String surfaceId, List<String> fields) {
		var message = MAPPER.createObjectNode();
		message.put("version", "1.0");
		var update = message.putObject("updateDataModel");
		update.put("surfaceId", surfaceId);
		var value = update.putObject("value");
		var form = value.putObject("form");
		for (var field : fields) {
			form.put(field, "");
		}
		return message;
	}

	private ObjectNode textField(String id, String label, String field) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "TextField");
		component.put("label", label);
		var value = component.putObject("value");
		value.put("@path", "/form/" + field);
		var checks = component.putArray("@checks");
		var check = checks.addObject();
		var condition = check.putObject("condition");
		condition.put("@call", "required");
		var args = condition.putObject("args");
		var argValue = args.putObject("value");
		argValue.put("@path", "/form/" + field);
		check.put("message", label + " is required");
		return component;
	}

	private ObjectNode submitButton(List<String> fields) {
		var component = MAPPER.createObjectNode();
		component.put("id", "submit");
		component.put("component", "Button");
		component.put("child", "submitLabel");
		component.put("variant", "primary");
		var action = component.putObject("action");
		var event = action.putObject("event");
		event.put("name", "submit");
		var context = event.putObject("context");
		for (var field : fields) {
			var entry = context.putObject(field);
			entry.put("@path", "/form/" + field);
		}
		return component;
	}

	private ObjectNode column(String id, List<String> children) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "Column");
		var ids = component.putArray("children");
		children.forEach(ids::add);
		return component;
	}

	private ObjectNode row(String id, List<String> children) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "Row");
		var ids = component.putArray("children");
		children.forEach(ids::add);
		return component;
	}

	private ObjectNode text(String id, String text) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "Text");
		component.put("text", text);
		return component;
	}

	private ObjectNode boundText(String id, String path) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "Text");
		var binding = component.putObject("text");
		binding.put("@path", path);
		return component;
	}

	private ObjectNode list(String id, String path, String templateId) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "List");
		var children = component.putObject("children");
		children.put("path", path);
		children.put("componentId", templateId);
		return component;
	}

	/**
	 * What a submitted form asks for: the run it starts and the input that run carries. A
	 * submission is not a continuation of the run that produced the form, so this is a
	 * new run's request rather than a resume of the old one.
	 *
	 * @param goal the goal the new run asks for
	 * @param input what the person submitted, as the new run's input
	 */
	public record FollowUpRun(String goal, String input) {
	}

}
