/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.evaluator.validator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;

final class SchemaYaml {

	/** {@code metadata.id} contract: an exact (unnormalized) lowercase ASCII slug. */
	static final int METADATA_ID_MAX_LENGTH = 64;

	private static final Pattern METADATA_ID_PATTERN = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");

	/** Longest raw {@code metadata.id} text repeated in a finding. */
	private static final int METADATA_ID_DISPLAY_LIMIT = 80;

	private SchemaYaml() {
	}

	// The +2 line offset accounts for the opening --- line plus the 0-based mark.
	static List<DuplicateKey> duplicateFrontmatterKeys(String frontmatterYaml) {
		Node root;
		try {
			Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
			// UTF-8 bytes rather than a String, see SchemaValidator.validateFrontmatter:
			// SnakeYAML's String reader chokes on supplementary characters that
			// straddle its internal buffer, which would silently drop duplicate-key
			// findings for long emoji-heavy frontmatter.
			root = yaml.compose(new org.yaml.snakeyaml.reader.UnicodeReader(new java.io.ByteArrayInputStream(
					frontmatterYaml.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
		}
		catch (RuntimeException ex) {
			return List.of();
		}
		List<DuplicateKey> duplicates = new ArrayList<>();
		Set<Node> visited = Collections.newSetFromMap(new IdentityHashMap<>());
		List<Object[]> stack = new ArrayList<>();
		if (root != null) {
			stack.add(new Object[] { root, "" });
		}
		while (!stack.isEmpty()) {
			Object[] frame = stack.remove(stack.size() - 1);
			Node node = (Node) frame[0];
			String prefix = (String) frame[1];
			if (!visited.add(node)) {
				continue;
			}
			if (node instanceof MappingNode mapping) {
				Set<String> seen = new java.util.HashSet<>();
				for (NodeTuple tuple : mapping.getValue()) {
					Node keyNode = tuple.getKeyNode();
					if (!(keyNode instanceof ScalarNode scalar) || "<<".equals(scalar.getValue())) {
						continue;
					}
					String key = prefix + scalar.getValue();
					if (seen.contains(scalar.getValue())) {
						duplicates.add(new DuplicateKey(key, scalar.getStartMark().getLine() + 2));
					}
					seen.add(scalar.getValue());
					stack.add(new Object[] { tuple.getValueNode(), key + "." });
				}
			}
			else if (node instanceof SequenceNode sequence) {
				for (Node item : sequence.getValue()) {
					stack.add(new Object[] { item, prefix });
				}
			}
		}
		duplicates.sort((a, b) -> Integer.compare(a.line(), b.line()));
		return duplicates;
	}

	static String metadataIdProblem(Object value) {
		if (!(value instanceof String text)) {
			return "must be a string (got " + pythonTypeName(value) + ")";
		}
		if (text.isEmpty()) {
			return "must not be empty";
		}
		int length = text.codePointCount(0, text.length());
		if (length > METADATA_ID_MAX_LENGTH) {
			return "must be at most " + METADATA_ID_MAX_LENGTH + " characters (got " + length + ")";
		}
		if (!METADATA_ID_PATTERN.matcher(text).matches()) {
			return "must be lowercase ASCII letters and digits, with single hyphens between them "
					+ "(for example 'my-skill'), and no surrounding whitespace";
		}
		return null;
	}

	// A non-string is named by type only: stringifying an alias graph would expand it
	// eagerly.
	static String displayMetadataId(Object value) {
		if (!(value instanceof String text)) {
			return "<" + pythonTypeName(value) + ">";
		}
		int length = text.codePointCount(0, text.length());
		if (length > METADATA_ID_DISPLAY_LIMIT) {
			return text.substring(0, text.offsetByCodePoints(0, METADATA_ID_DISPLAY_LIMIT)) + "\u2026";
		}
		return text;
	}

	static String pythonTypeName(Object value) {
		if (value == null) {
			return "NoneType";
		}
		if (value instanceof String) {
			return "str";
		}
		if (value instanceof Boolean) {
			return "bool";
		}
		if (value instanceof Integer || value instanceof Long || value instanceof Short || value instanceof Byte
				|| value instanceof java.math.BigInteger) {
			return "int";
		}
		if (value instanceof Double || value instanceof Float || value instanceof java.math.BigDecimal) {
			return "float";
		}
		if (value instanceof List || value instanceof Object[]) {
			return "list";
		}
		if (value instanceof Map) {
			return "dict";
		}
		if (value instanceof Set) {
			return "set";
		}
		if (value instanceof java.util.Date) {
			return "date";
		}
		return value.getClass().getSimpleName().toLowerCase(java.util.Locale.ROOT);
	}

	static String renderKey(Object key) {
		if (key == null) {
			return "null";
		}
		if (key instanceof Boolean bool) {
			return bool ? "true" : "false";
		}
		if (key instanceof java.util.Date date) {
			// SnakeYAML parses a YAML date as UTC midnight; render it in UTC so the
			// key text matches the value as written, whatever the host timezone is.
			java.text.SimpleDateFormat format = new java.text.SimpleDateFormat("yyyy-MM-dd");
			format.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
			return format.format(date);
		}
		return String.valueOf(key);
	}

	record DuplicateKey(String key, int line) {
	}

}
