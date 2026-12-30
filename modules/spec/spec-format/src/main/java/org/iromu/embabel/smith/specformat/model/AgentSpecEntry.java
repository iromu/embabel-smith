/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import java.util.Set;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.annotation.JsonSerialize;

/**
 * One entry of a multi-agent specification's {@code agents} list: a bare name names a
 * member spec by its manifest name, while an entry object may additionally carry the
 * member's {@code computedHash}, {@code version}, {@code createdAt} and
 * {@code updatedAt}.
 *
 * @author Ivan Rodriguez
 */
@JsonInclude(Include.NON_NULL)
@JsonSerialize(using = AgentSpecEntry.Serializer.class)
@JsonDeserialize(using = AgentSpecEntry.Deserializer.class)
public record AgentSpecEntry(String name, String computedHash, String version, String createdAt, String updatedAt) {

	private static final Set<String> KNOWN_KEYS = Set.of("name", "computedHash", "version", "createdAt", "updatedAt");

	/**
	 * The name-only form: an entry that names a member spec without carrying provenance.
	 * @param name the member spec's name
	 * @return the entry
	 */
	public static AgentSpecEntry of(String name) {
		return new AgentSpecEntry(name, null, null, null, null);
	}

	/**
	 * Accepts either form of the entry and refuses anything else: a bare name, or an
	 * object whose keys are {@code name}, {@code computedHash}, {@code version},
	 * {@code createdAt} and {@code updatedAt}. An unknown key throws — the reader
	 * surfaces it as a parse failure rather than dropping the entry in silence.
	 */
	public static final class Deserializer extends ValueDeserializer<AgentSpecEntry> {

		@Override
		public AgentSpecEntry deserialize(JsonParser parser, DeserializationContext context) {
			JsonNode node = parser.readValueAsTree();
			if (node.isTextual()) {
				return of(node.asText());
			}
			if (!node.isObject()) {
				return context.reportInputMismatch(AgentSpecEntry.class,
						"an agents entry is either a member spec name or an entry object, not %s", node.getNodeType());
			}
			for (String key : node.propertyNames()) {
				if (!KNOWN_KEYS.contains(key)) {
					return context.reportInputMismatch(AgentSpecEntry.class,
							"an agents entry object carries '" + key
									+ "', which the format does not implement; its keys are 'name',"
									+ " 'computedHash', 'version', 'createdAt' and 'updatedAt'");
				}
			}
			JsonNode name = node.get("name");
			if ((name == null) || !name.isTextual()) {
				return context.reportInputMismatch(AgentSpecEntry.class, "an agents entry object must name a 'name'");
			}
			return new AgentSpecEntry(name.asText(), textual(node, "computedHash", context),
					textual(node, "version", context), textual(node, "createdAt", context),
					textual(node, "updatedAt", context));
		}

		private static String textual(JsonNode node, String key, DeserializationContext context) {
			JsonNode value = node.get(key);
			if (value == null) {
				return null;
			}
			if (!value.isTextual()) {
				context.reportInputMismatch(AgentSpecEntry.class, "an agents entry's '" + key + "' must be a string");
			}
			return value.asText();
		}

	}

	/**
	 * Writes the entry in the form it was read: an entry carrying nothing but its name as
	 * the bare name, and anything carrying more as an object with only the keys it
	 * declares.
	 */
	public static final class Serializer extends ValueSerializer<AgentSpecEntry> {

		@Override
		public void serialize(AgentSpecEntry value, JsonGenerator gen, SerializationContext context) {
			if ((value.computedHash() == null) && (value.version() == null) && (value.createdAt() == null)
					&& (value.updatedAt() == null)) {
				gen.writeString(value.name());
				return;
			}
			gen.writeStartObject();
			gen.writeStringProperty("name", value.name());
			if (value.computedHash() != null) {
				gen.writeStringProperty("computedHash", value.computedHash());
			}
			if (value.version() != null) {
				gen.writeStringProperty("version", value.version());
			}
			if (value.createdAt() != null) {
				gen.writeStringProperty("createdAt", value.createdAt());
			}
			if (value.updatedAt() != null) {
				gen.writeStringProperty("updatedAt", value.updatedAt());
			}
			gen.writeEndObject();
		}

	}

}
