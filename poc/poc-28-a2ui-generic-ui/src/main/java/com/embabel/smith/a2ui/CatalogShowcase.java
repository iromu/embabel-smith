/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * The POC's catalog showcase: one surface that exercises every component of the A2UI
 * Basic Catalog — Text, Image, Icon, Video, AudioPlayer, Row, Column, List, Card, Tabs,
 * Modal, Divider, Button, TextField, CheckBox, ChoicePicker, Slider and DateTimeInput —
 * composed by the same deterministic, model-free path as the pack flows. It is a
 * demonstration surface rather than a pack presentation: it reads no trace record, and
 * its data enters only through its own data model.
 *
 * <p>
 * The surface also carries the interactive leg of the POC: a topic field and a submit
 * button whose event a host turns into a follow-up run via
 * {@link A2uiEmitter#followUpFrom}.
 *
 * @author Ivan Rodriguez
 */
public final class CatalogShowcase {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	/**
	 * The showcase surface's id. A host renders this surface first and replaces it with
	 * the follow-up run's surface once a submission is dispatched.
	 */
	public static final String SURFACE_ID = "showcase";

	/**
	 * Composes the full Basic Catalog showcase surface as A2UI v1.0 wire messages.
	 * @return the createSurface, updateComponents and updateDataModel messages, in order
	 */
	public ArrayNode messages() {
		var messages = MAPPER.createArrayNode();
		messages.add(createSurface(SURFACE_ID));
		messages.add(updateComponents(SURFACE_ID));
		messages.add(updateDataModel(SURFACE_ID));
		return messages;
	}

	private ObjectNode createSurface(String surfaceId) {
		var message = MAPPER.createObjectNode();
		message.put("version", "1.0");
		var create = message.putObject("createSurface");
		create.put("surfaceId", surfaceId);
		create.put("catalogId", A2uiEmitter.CATALOG_ID);
		return message;
	}

	private ObjectNode updateComponents(String surfaceId) {
		var message = MAPPER.createObjectNode();
		message.put("version", "1.0");
		var update = message.putObject("updateComponents");
		update.put("surfaceId", surfaceId);
		var components = update.putArray("components");

		components.add(column("root", List.of("title", "intro", "dividerTop", "tabs", "dividerBottom", "briefCard")));
		components.add(text("title", "# A2UI Basic Catalog — live showcase"));
		components.add(text("intro", "Every component below comes from the **Basic Catalog** and renders "
				+ "through the unmodified official renderer. No per-pack code, no model call."));
		components.add(divider("dividerTop"));

		components.add(tabs("tabs",
				List.of(Map.of("title", "Layout", "child", "layoutTab"), Map.of("title", "Media", "child", "mediaTab"),
						Map.of("title", "Overlay", "child", "overlayTab"),
						Map.of("title", "Inputs", "child", "inputsTab"))));

		// Layout tab: List bound to a data array, plus Row/Card weights.
		components.add(column("layoutTab", List.of("listCard", "weightsRow")));
		components.add(card("listCard", "listCardInner", null));
		components.add(column("listCardInner", List.of("listTitle", "itemsList")));
		components.add(text("listTitle", "**List** — one row per item, bound to a data array"));
		components.add(list("itemsList", "/items", "itemRow"));
		components.add(row("itemRow", List.of("itemName", "itemKind")));
		components.add(boundText("itemName", "name"));
		components.add(boundText("itemKind", "kind"));
		components.add(row("weightsRow", List.of("weightCardA", "weightCardB")));
		components.add(card("weightCardA", "weightTextA", 2));
		components.add(text("weightTextA", "A Card with weight 2"));
		components.add(card("weightCardB", "weightTextB", 1));
		components.add(text("weightTextB", "A Card with weight 1"));

		// Media tab: Icon, Image, Video, AudioPlayer.
		components.add(column("mediaTab", List.of("mediaRow", "videoDemo", "audioDemo", "mediaNote")));
		components.add(row("mediaRow", List.of("iconDemo", "imageDemo")));
		components.add(icon("iconDemo", "star"));
		components.add(image("imageDemo", inlineSvgDataUri()));
		components.add(video("videoDemo", "https://www.w3schools.com/html/mov_bbb.mp4"));
		components.add(audioPlayer("audioDemo", "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3",
				"Sample audio"));
		components.add(caption("mediaNote", "Icon and Image render offline; video and audio stream from the "
				+ "network, and the components render regardless."));

		// Overlay tab: Modal with a Text trigger (a Button would require an action).
		components.add(column("overlayTab", List.of("modalDemo", "overlayNote")));
		components.add(modal("modalDemo", "modalTrigger", "modalContent"));
		components.add(text("modalTrigger", "Open the modal"));
		components.add(column("modalContent", List.of("modalTitle", "modalBody")));
		components.add(text("modalTitle", "## A modal"));
		components.add(text("modalBody",
				"The modal renders its content in a dialog above the surface, " + "opened by clicking the trigger."));
		components.add(caption("overlayNote", "Click the trigger above to open the modal."));

		// Inputs tab: TextField, CheckBox, ChoicePicker, Slider, DateTimeInput.
		components.add(column("inputsTab", List.of("demoTextField", "demoCheckBox", "demoChoicePicker", "demoSlider",
				"demoDateTime", "inputsNote")));
		components.add(textField("demoTextField", "Text field", "/demo/text", "Type anything"));
		components.add(checkBox("demoCheckBox", "I have read the spec", "/demo/check"));
		components.add(choicePicker("demoChoicePicker", "Preferred format", "/demo/format",
				List.of(Map.of("label", "Markdown", "value", "md"), Map.of("label", "HTML", "value", "html"),
						Map.of("label", "PDF", "value", "pdf"))));
		components.add(slider("demoSlider", "Depth", 0, 100, 10, "/demo/depth"));
		components.add(dateTimeInput("demoDateTime", "Needed by", "/demo/when"));
		components.add(caption("inputsNote", "Each input is bound to the data model under /demo."));

		components.add(divider("dividerBottom"));

		// The interactive leg: a topic field and a submit button that starts a follow-up
		// run.
		components.add(card("briefCard", "briefColumn", null));
		components.add(column("briefColumn", List.of("briefTitle", "briefIntro", "briefTopic", "briefSubmit")));
		components.add(text("briefTitle", "### Request a topic brief"));
		components.add(text("briefIntro", "Submitting starts a **new run** that carries your input — the "
				+ "surface is then replaced by that run's result."));
		components.add(requiredTextField("briefTopic", "Topic", "/form/topic", "e.g. quantum computing"));
		components.add(actionButton("briefSubmit", "briefSubmitLabel", "submit", Map.of("topic", "/form/topic")));
		components.add(text("briefSubmitLabel", "Submit"));

		return message;
	}

	private ObjectNode updateDataModel(String surfaceId) {
		var message = MAPPER.createObjectNode();
		message.put("version", "1.0");
		var update = message.putObject("updateDataModel");
		update.put("surfaceId", surfaceId);
		var value = update.putObject("value");
		var items = value.putArray("items");
		items.addObject().put("name", "Deterministic emitter").put("kind", "pure function");
		items.addObject().put("name", "Wire messages").put("kind", "A2UI v1.0");
		items.addObject().put("name", "Pinned renderer").put("kind", "@a2ui/lit 0.17.0");
		var demo = value.putObject("demo");
		demo.put("text", "");
		demo.put("check", false);
		demo.putArray("format");
		demo.put("depth", 50);
		demo.put("when", "");
		var form = value.putObject("form");
		form.put("topic", "");
		return message;
	}

	// --- component builders ---------------------------------------------------------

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

	private ObjectNode caption(String id, String text) {
		var component = text(id, text);
		component.put("variant", "caption");
		return component;
	}

	private ObjectNode boundText(String id, String path) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "Text");
		component.putObject("text").put("@path", path);
		return component;
	}

	private ObjectNode divider(String id) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "Divider");
		return component;
	}

	private ObjectNode card(String id, String child, Integer weight) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "Card");
		component.put("child", child);
		if (weight != null) {
			component.put("weight", weight);
		}
		return component;
	}

	private ObjectNode tabs(String id, List<Map<String, String>> tabs) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "Tabs");
		var array = component.putArray("tabs");
		for (var tab : tabs) {
			var entry = array.addObject();
			entry.put("title", tab.get("title"));
			entry.put("child", tab.get("child"));
		}
		return component;
	}

	private ObjectNode modal(String id, String trigger, String content) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "Modal");
		component.put("trigger", trigger);
		component.put("content", content);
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

	private ObjectNode icon(String id, String name) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "Icon");
		component.put("name", name);
		return component;
	}

	private ObjectNode image(String id, String url) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "Image");
		component.put("url", url);
		component.put("description", "An inline SVG rendered without the network");
		component.put("variant", "smallFeature");
		return component;
	}

	private ObjectNode video(String id, String url) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "Video");
		component.put("url", url);
		return component;
	}

	private ObjectNode audioPlayer(String id, String url, String description) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "AudioPlayer");
		component.put("url", url);
		component.put("description", description);
		return component;
	}

	private ObjectNode textField(String id, String label, String path, String placeholder) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "TextField");
		component.put("label", label);
		component.putObject("value").put("@path", path);
		component.put("placeholder", placeholder);
		return component;
	}

	private ObjectNode requiredTextField(String id, String label, String path, String placeholder) {
		var component = textField(id, label, path, placeholder);
		var check = component.putArray("@checks").addObject();
		var condition = check.putObject("condition");
		condition.put("@call", "required");
		condition.putObject("args").putObject("value").put("@path", path);
		check.put("message", label + " is required");
		return component;
	}

	private ObjectNode checkBox(String id, String label, String path) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "CheckBox");
		component.put("label", label);
		component.putObject("value").put("@path", path);
		return component;
	}

	private ObjectNode choicePicker(String id, String label, String path, List<Map<String, String>> options) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "ChoicePicker");
		component.put("label", label);
		var array = component.putArray("options");
		for (var option : options) {
			var entry = array.addObject();
			entry.put("label", option.get("label"));
			entry.put("value", option.get("value"));
		}
		component.putObject("value").put("@path", path);
		component.put("displayStyle", "chips");
		return component;
	}

	private ObjectNode slider(String id, String label, int min, int max, int steps, String path) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "Slider");
		component.put("label", label);
		component.put("min", min);
		component.put("max", max);
		component.put("steps", steps);
		component.putObject("value").put("@path", path);
		return component;
	}

	private ObjectNode dateTimeInput(String id, String label, String path) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "DateTimeInput");
		component.put("label", label);
		component.putObject("value").put("@path", path);
		component.put("enableDate", true);
		return component;
	}

	private ObjectNode actionButton(String id, String child, String actionName, Map<String, String> contextPaths) {
		var component = MAPPER.createObjectNode();
		component.put("id", id);
		component.put("component", "Button");
		component.put("child", child);
		component.put("variant", "primary");
		var event = component.putObject("action").putObject("event");
		event.put("name", actionName);
		var context = event.putObject("context");
		contextPaths.forEach((key, path) -> context.putObject(key).put("@path", path));
		return component;
	}

	/**
	 * A small inline SVG so the Image component renders without the network.
	 * @return a data: URI holding a Base64-encoded SVG
	 */
	private static String inlineSvgDataUri() {
		var svg = "<svg xmlns='http://www.w3.org/2000/svg' width='160' height='100'>"
				+ "<rect width='160' height='100' rx='12' fill='#4f46e5'/>"
				+ "<text x='80' y='58' font-family='sans-serif' font-size='20' fill='#ffffff' "
				+ "text-anchor='middle'>A2UI</text></svg>";
		return "data:image/svg+xml;base64," + Base64.getEncoder().encodeToString(svg.getBytes(StandardCharsets.UTF_8));
	}

}
