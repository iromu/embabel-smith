/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import java.io.IOException;
import java.util.Iterator;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;

/**
 * One entry of a pack's {@code response} presentation mapping: how a single attribute of
 * the goal's output renders. A bare string in the declaration names the widget kind
 * alone; the object form adds the chart {@code kind} (graph only) and
 * {@code collapsible}.
 *
 * @author Ivan Rodriguez
 */
@JsonInclude(Include.NON_NULL)
@JsonDeserialize(using = ResponseWidget.Deserializer.class)
public record ResponseWidget(String widget, String kind, Boolean collapsible) {

	/**
	 * Accepts either form of the declaration and refuses anything else: a bare string, or
	 * an object whose keys are {@code widget} (required), {@code kind} and
	 * {@code collapsible}. An unknown key throws — the reader surfaces it as a parse
	 * failure rather than dropping the declaration in silence.
	 */
	public static final class Deserializer extends JsonDeserializer<ResponseWidget> {

		private static final Set<String> KNOWN_KEYS = Set.of("widget", "kind", "collapsible");

		@Override
		public ResponseWidget deserialize(JsonParser parser, DeserializationContext context) throws IOException {
			JsonNode node = parser.readValueAsTree();
			if (node.isTextual()) {
				return new ResponseWidget(node.asText(), null, null);
			}
			if (!node.isObject()) {
				return (ResponseWidget) context.reportInputMismatch(ResponseWidget.class,
						"a response declaration is either a widget name or an object, not %s", node.getNodeType());
			}
			for (Iterator<String> fields = node.fieldNames(); fields.hasNext();) {
				String key = fields.next();
				if (!KNOWN_KEYS.contains(key)) {
					throw new JsonMappingException(parser,
							"a response declaration object carries '" + key
									+ "', which the format does not implement; its keys are 'widget', 'kind' and"
									+ " 'collapsible' only");
				}
			}
			JsonNode widget = node.get("widget");
			if (widget == null || !widget.isTextual()) {
				return (ResponseWidget) context.reportInputMismatch(ResponseWidget.class,
						"a response declaration object must name a 'widget'");
			}
			JsonNode kind = node.get("kind");
			if (kind != null && !kind.isTextual()) {
				return (ResponseWidget) context.reportInputMismatch(ResponseWidget.class,
						"a response declaration's 'kind' must be a string");
			}
			JsonNode collapsible = node.get("collapsible");
			if (collapsible != null && !collapsible.isBoolean()) {
				return (ResponseWidget) context.reportInputMismatch(ResponseWidget.class,
						"a response declaration's 'collapsible' must be a boolean");
			}
			return new ResponseWidget(widget.asText(), (kind != null) ? kind.asText() : null,
					(collapsible != null) ? collapsible.asBoolean() : null);
		}

	}
}
