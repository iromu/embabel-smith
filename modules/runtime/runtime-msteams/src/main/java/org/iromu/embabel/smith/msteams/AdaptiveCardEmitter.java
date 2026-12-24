/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import java.util.ArrayList;

import org.iromu.embabel.smith.runtime.AgentSpecRunService.RunResult;
import org.iromu.embabel.smith.specformat.model.ResponseWidget;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

// The pack's response mapping as Adaptive Card JSON: each declared field becomes a label
// and a widget — text as a TextBlock, code as a monospace one, graph as a FactSet, the
// chart's fallback, the card vocabulary carrying no canvas. Teams draws the card; the
// module never renders anything itself.
final class AdaptiveCardEmitter {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private AdaptiveCardEmitter() {
	}

	// The run's rich card, or null when nothing renders richly — no response mapping, a
	// failed run, or output that is not an object — so the caller answers with the text
	// card instead.
	static ObjectNode cardFor(RunResult result) {
		var response = (result.presentation() != null) ? result.presentation().response() : null;
		var output = (result.outputJson() != null) ? result.outputJson() : MAPPER.valueToTree(result.output());
		if ((response == null) || response.isEmpty() || !result.success() || (output == null) || !output.isObject()) {
			return null;
		}
		var card = MAPPER.createObjectNode();
		card.put("type", "AdaptiveCard");
		card.put("$schema", "http://adaptivecards.io/schemas/adaptive-card.json");
		card.put("version", "1.5");
		var body = card.putArray("body");
		for (var entry : response.entrySet()) {
			var label = body.addObject();
			label.put("type", "TextBlock");
			label.put("text", labelOf(entry.getKey()));
			label.put("weight", "bolder");
			label.put("wrap", true);
			widgetOf(body, entry.getValue(), output.get(entry.getKey()));
		}
		return card;
	}

	private static void widgetOf(ArrayNode body, ResponseWidget widget, JsonNode value) {
		var kind = (widget != null) ? widget.widget() : "text";
		switch (kind) {
			case "code" -> {
				var block = body.addObject();
				block.put("type", "TextBlock");
				block.put("text", textForm(value));
				block.put("fontType", "Monospace");
				block.put("wrap", true);
			}
			case "graph" -> {
				if (factSetOf(body, value) == null) {
					// Nothing numeric to lay out as facts: the graph degrades to its text
					// form.
					textWidget(body, value);
				}
			}
			default -> textWidget(body, value);
		}
	}

	private static void textWidget(ArrayNode body, JsonNode value) {
		var block = body.addObject();
		block.put("type", "TextBlock");
		block.put("text", textForm(value));
		block.put("wrap", true);
	}

	// The rows as facts: the first textual column labels each row and the numeric ones
	// carry its values, the way the chart widget reads them. Null when the value is not
	// rows with something numeric in them, and the widget falls back to text.
	private static ObjectNode factSetOf(ArrayNode body, JsonNode value) {
		if ((value == null) || !value.isArray() || value.isEmpty() || !value.get(0).isObject()) {
			return null;
		}
		var first = value.get(0);
		String labelKey = null;
		var series = new ArrayList<String>();
		for (var key : first.propertyNames()) {
			var cell = first.get(key);
			if (cell.isNumber()) {
				series.add(key);
			}
			else if ((labelKey == null) && cell.isTextual()) {
				labelKey = key;
			}
		}
		if (series.isEmpty()) {
			return null;
		}
		var facts = body.addObject();
		facts.put("type", "FactSet");
		var rows = facts.putArray("facts");
		for (var row : value) {
			var fact = rows.addObject();
			fact.put("title", (labelKey != null) ? row.path(labelKey).asText() : "");
			fact.put("value",
					series.stream()
						.map((name) -> name + ": " + row.path(name).asText())
						.reduce((left, right) -> left + ", " + right)
						.orElse(""));
		}
		return facts;
	}

	// A field name reads as a label: underscores become spaces and the first letter caps,
	// so row_count reads "Row count".
	private static String labelOf(String name) {
		var spaced = name.replace('_', ' ');
		if (spaced.isEmpty()) {
			return spaced;
		}
		return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
	}

	// A value node reads as itself; a structured one reads as its JSON, never its class's
	// toString.
	private static String textForm(JsonNode value) {
		if ((value == null) || value.isNull()) {
			return "";
		}
		return value.isValueNode() ? value.asText() : MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(value);
	}

}
