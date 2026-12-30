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
 * One entry of a step's {@code references} declaration: a bare name asks for a reference
 * the spec already carries, while an object declares the reference itself — the name the
 * steps ask for, the {@code kind} the runtime constructs it from, the {@code path} the
 * kind is built from, and the {@code scripts} and {@code unfolding} switches.
 *
 * @author Ivan Rodriguez
 */
@JsonInclude(Include.NON_NULL)
@JsonSerialize(using = ReferenceSpec.Serializer.class)
@JsonDeserialize(using = ReferenceSpec.Deserializer.class)
public record ReferenceSpec(String name, String kind, String path, Boolean scripts, Boolean unfolding) {

	private static final Set<String> KNOWN_KEYS = Set.of("name", "kind", "path", "scripts", "unfolding");

	/**
	 * The name-only form: an entry that asks for a reference by name without declaring
	 * what it is.
	 * @param name the reference's name
	 * @return the entry
	 */
	public static ReferenceSpec of(String name) {
		return new ReferenceSpec(name, null, null, null, null);
	}

	/**
	 * Whether this entry declares a reference for the runtime to construct rather than
	 * merely asks for one the spec carries.
	 * @return true when a kind is declared
	 */
	public boolean isDeclaration() {
		return this.kind != null;
	}

	/**
	 * Accepts either form of the entry and refuses anything else: a bare name, or an
	 * object whose keys are {@code name}, {@code kind}, {@code path}, {@code scripts} and
	 * {@code unfolding}. An unknown key throws — the reader surfaces it as a parse
	 * failure rather than dropping the declaration in silence.
	 */
	public static final class Deserializer extends ValueDeserializer<ReferenceSpec> {

		@Override
		public ReferenceSpec deserialize(JsonParser parser, DeserializationContext context) {
			JsonNode node = parser.readValueAsTree();
			if (node.isTextual()) {
				return of(node.asText());
			}
			if (!node.isObject()) {
				return (ReferenceSpec) context.reportInputMismatch(ReferenceSpec.class,
						"a references entry is either a reference name or a declaration object, not %s",
						node.getNodeType());
			}
			for (String key : node.propertyNames()) {
				if (!KNOWN_KEYS.contains(key)) {
					return context.reportInputMismatch(ReferenceSpec.class,
							"a references declaration object carries '" + key
									+ "', which the format does not implement; its keys are 'name', 'kind', 'path',"
									+ " 'scripts' and 'unfolding'");
				}
			}
			JsonNode name = node.get("name");
			if ((name == null) || !name.isTextual()) {
				return context.reportInputMismatch(ReferenceSpec.class,
						"a references declaration object must name a 'name'");
			}
			JsonNode kind = node.get("kind");
			if ((kind != null) && !kind.isTextual()) {
				return context.reportInputMismatch(ReferenceSpec.class,
						"a references declaration's 'kind' must be a" + " string");
			}
			JsonNode path = node.get("path");
			if ((path != null) && !path.isTextual()) {
				return context.reportInputMismatch(ReferenceSpec.class,
						"a references declaration's 'path' must be a" + " string");
			}
			JsonNode scripts = node.get("scripts");
			if ((scripts != null) && !scripts.isBoolean()) {
				return context.reportInputMismatch(ReferenceSpec.class,
						"a references declaration's 'scripts' must be" + " a boolean");
			}
			JsonNode unfolding = node.get("unfolding");
			if ((unfolding != null) && !unfolding.isBoolean()) {
				return context.reportInputMismatch(ReferenceSpec.class,
						"a references declaration's 'unfolding' must" + " be a boolean");
			}
			return new ReferenceSpec(name.asText(), (kind != null) ? kind.asText() : null,
					(path != null) ? path.asText() : null, (scripts != null) ? scripts.asBoolean() : null,
					(unfolding != null) ? unfolding.asBoolean() : null);
		}

	}

	/**
	 * Writes the entry in the form it was read: an entry carrying nothing but its name as
	 * the bare name, and anything carrying more as an object with only the keys it
	 * declares. The object form does not require a kind, so an entry read with a path,
	 * scripts or unfolding but no kind keeps those fields through a round trip.
	 */
	public static final class Serializer extends ValueSerializer<ReferenceSpec> {

		@Override
		public void serialize(ReferenceSpec value, JsonGenerator gen, SerializationContext context) {
			if ((value.kind() == null) && (value.path() == null) && (value.scripts() == null)
					&& (value.unfolding() == null)) {
				gen.writeString(value.name());
				return;
			}
			gen.writeStartObject();
			gen.writeStringProperty("name", value.name());
			if (value.kind() != null) {
				gen.writeStringProperty("kind", value.kind());
			}
			if (value.path() != null) {
				gen.writeStringProperty("path", value.path());
			}
			if (value.scripts() != null) {
				gen.writeBooleanProperty("scripts", value.scripts());
			}
			if (value.unfolding() != null) {
				gen.writeBooleanProperty("unfolding", value.unfolding());
			}
			gen.writeEndObject();
		}

	}

}
