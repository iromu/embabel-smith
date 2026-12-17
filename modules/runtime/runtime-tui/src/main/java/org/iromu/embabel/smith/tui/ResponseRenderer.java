/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.tamboui.layout.Constraint;
import dev.tamboui.style.Color;
import dev.tamboui.toolkit.Toolkit;
import dev.tamboui.toolkit.element.Element;
import dev.tamboui.widgets.chart.Axis;
import dev.tamboui.widgets.chart.Dataset;
import dev.tamboui.widgets.chart.GraphType;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.theme.EmbabelSmithTheme;
import org.iromu.embabel.smith.specformat.model.ResponseWidget;

// The terminal reading of a pack's response presentation mapping: text reads as a
// labelled line, code as a text area, graph as a chart inferred from the rows. The
// browser surface renders the same declaration; the readings diverge only where the
// terminal has no widget for it.
final class ResponseRenderer {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static final Set<String> CHART_TYPES = Set.of("bar", "line", "pie");

	// The terminal chart is a compact glance — two border lines over six plot lines —
	// so a whole response keeps its fields on screen; the field column adds the label.
	private static final int CHART_HEIGHT = 8;

	private ResponseRenderer() {
	}

	// null when the run carries nothing renderable: a failed run, no declaration, no
	// response mapping, or no structured output to read the fields from. The fields
	// scroll as whole units: the offset lives in the session because the element tree
	// is rebuilt every frame.
	static Element render(AgentSpecRunService.RunResult result, Set<String> expanded, int selection, int scroll,
			EmbabelSmithTheme theme) {
		var names = responseFields(result);
		if (names.isEmpty()) {
			return null;
		}
		var collapsibles = collapsibleFields(result);
		var fields = new ArrayList<Element>();
		for (var name : names) {
			fields.add(fieldElement(name, result.outputJson().get(name), result.presentation().response().get(name),
					collapsibles, selection, expanded, theme));
		}
		var scrollable = Toolkit.scrollable(fields.toArray(Element[]::new));
		scrollable.state().contentLength(fields.size()).position(scroll);
		return scrollable;
	}

	// The declared fields the run's structured output actually carries, in declaration
	// order: the run screen's scroll keys move over exactly this list.
	static List<String> responseFields(AgentSpecRunService.RunResult result) {
		if (!renderable(result)) {
			return List.of();
		}
		var names = new ArrayList<String>();
		for (var entry : result.presentation().response().entrySet()) {
			var value = result.outputJson().get(entry.getKey());
			if ((value != null) && !value.isNull()) {
				names.add(entry.getKey());
			}
		}
		return List.copyOf(names);
	}

	// The fields a collapsible code declaration names, in declaration order: the run
	// screen's selection keys move over exactly this list.
	static List<String> collapsibleFields(AgentSpecRunService.RunResult result) {
		var names = new ArrayList<String>();
		for (var name : responseFields(result)) {
			var widget = result.presentation().response().get(name);
			if ("code".equals(widget.widget()) && Boolean.TRUE.equals(widget.collapsible())) {
				names.add(name);
			}
		}
		return List.copyOf(names);
	}

	private static boolean renderable(AgentSpecRunService.RunResult result) {
		return (result != null) && result.success() && (result.presentation() != null)
				&& (result.presentation().response() != null) && (result.outputJson() != null)
				&& result.outputJson().isObject();
	}

	private static Element fieldElement(String name, JsonNode value, ResponseWidget widget, List<String> collapsibles,
			int selection, Set<String> expanded, EmbabelSmithTheme theme) {
		return switch (widget.widget()) {
			case "code" -> codeField(name, value, widget, collapsibles, selection, expanded, theme);
			case "graph" -> graphField(name, value, widget, theme);
			default -> Toolkit.column(Toolkit.text(responseLabel(name)).bold().fg(ink(theme)),
					Toolkit.text(textForm(value)).fg(ink(theme)));
		};
	}

	// A collapsed code field reads as one summary line, the terminal's <summary>: the
	// selected one carries the primary colour. Expanded, the label sits above the text
	// area as the browser's heading sits above its block.
	private static Element codeField(String name, JsonNode value, ResponseWidget widget, List<String> collapsibles,
			int selection, Set<String> expanded, EmbabelSmithTheme theme) {
		if (Boolean.TRUE.equals(widget.collapsible()) && !expanded.contains(name)) {
			return Toolkit.text("▸ " + responseLabel(name))
				.fg(Color.hex((collapsibles.indexOf(name) == selection) ? theme.primary() : theme.ink()));
		}
		return Toolkit.column(Toolkit.text(responseLabel(name)).bold().fg(ink(theme)),
				Toolkit.textArea().text(textForm(value)).rounded().borderColor(Color.hex(theme.border())));
	}

	private static Element graphField(String name, JsonNode rows, ResponseWidget widget, EmbabelSmithTheme theme) {
		var shape = chartShape(rows, widget.kind());
		var label = Toolkit.text(responseLabel(name)).bold().fg(ink(theme));
		if (shape == null) {
			return Toolkit.column(label, degradedRows(rows, theme));
		}
		return Toolkit.column(label, chartWidget(shape, rows, theme)).constraint(Constraint.length(CHART_HEIGHT + 1));
	}

	private static Element chartWidget(ChartShape shape, JsonNode rows, EmbabelSmithTheme theme) {
		var chart = Toolkit.chart();
		var yMax = 0.0;
		for (var series : shape.series()) {
			var dataset = Dataset.builder().name(series).graphType(graphTypeOf(shape.kind()));
			for (var i = 0; i < rows.size(); i++) {
				var point = rows.get(i).get(series);
				var value = ((point != null) && point.isNumber()) ? point.asDouble() : 0.0;
				yMax = Math.max(yMax, value);
				dataset.addPoint(i, value);
			}
			chart.dataset(dataset.build());
		}
		if (shape.series().size() == 1) {
			chart.hideLegend();
		}
		var labels = new ArrayList<String>();
		for (var i = 0; i < rows.size(); i++) {
			var label = rows.get(i).get(shape.xKey());
			labels.add(((label != null) && label.isTextual()) ? label.asText() : String.valueOf(i));
		}
		// The chart widget scales nothing: an axis left at its default bounds of 0..0
		// forces its range to 1, so every value past 1 clamps to the plot's top and
		// every point past 1 to its right edge. The bounds come from the data instead —
		// points at x=i across the plot, a zero baseline up to the tallest value.
		chart.xAxis(
				Axis.builder().bounds(0, Math.max(rows.size() - 1, 1)).labels(labels.toArray(String[]::new)).build());
		chart.yAxis(Axis.builder().bounds(0, (yMax > 0) ? yMax : 1).build());
		return chart.rounded().borderColor(Color.hex(theme.border())).constraint(Constraint.length(CHART_HEIGHT));
	}

	// The rows carry nothing numeric: the chart degrades to its text form, as the
	// browser surface's degrades to its own.
	private static Element degradedRows(JsonNode rows, EmbabelSmithTheme theme) {
		var lines = new ArrayList<Element>();
		if (rows.isArray()) {
			for (var row : rows) {
				lines.add(Toolkit.text(row.toString()).fg(ink(theme)));
			}
		}
		else {
			lines.add(Toolkit.text(textForm(rows)).fg(ink(theme)));
		}
		return Toolkit.column(lines.toArray(Element[]::new));
	}

	// Tamboui draws no pie: the browser surface's pie reading degrades here to bars.
	private static GraphType graphTypeOf(String kind) {
		return switch (kind) {
			case "line" -> GraphType.LINE;
			default -> GraphType.BAR;
		};
	}

	// The rows' shape decides the chart, read exactly as the browser surface reads them:
	// the first textual column labels the axis, the numeric columns are the series, and a
	// declared kind overrides the inference.
	private static ChartShape chartShape(JsonNode rows, String declaredKind) {
		if ((rows == null) || !rows.isArray() || rows.isEmpty() || !rows.get(0).isObject()) {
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
			else if ((xKey == null) && value.isTextual()) {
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
		else if ((series.size() == 1) && (rows.size() <= 12)) {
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
		return (value != null) && value.isTextual() && value.asText().matches("\\d{4}-\\d{2}-\\d{2}.*");
	}

	// A value node reads as itself; a structured one reads as its JSON, never its class's
	// toString.
	private static String textForm(JsonNode value) {
		if ((value == null) || value.isNull()) {
			return "";
		}
		return value.isValueNode() ? value.asText() : prettyJson(value);
	}

	private static String prettyJson(JsonNode node) {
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

	private static Color ink(EmbabelSmithTheme theme) {
		return Color.hex(theme.ink());
	}

	private record ChartShape(String kind, String xKey, List<String> series) {
	}

}
