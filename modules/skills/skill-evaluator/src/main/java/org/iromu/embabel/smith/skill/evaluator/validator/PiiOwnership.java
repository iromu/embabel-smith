/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.evaluator.validator;

import java.io.StringReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.iromu.embabel.smith.skill.evaluator.util.Constants;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.Mark;
import org.yaml.snakeyaml.events.AliasEvent;
import org.yaml.snakeyaml.events.Event;
import org.yaml.snakeyaml.events.NodeEvent;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;
import org.yaml.snakeyaml.nodes.Tag;

// Ownership is a check, not a suppression: declared contacts land in ownership_emails and stay blocking.
final class PiiOwnership {

	/**
	 * Python {@code _EMAIL} under {@code re.ASCII}: {@code \s} spelled out (no UNICODE
	 * flag in Java).
	 */
	private static final String ASCII_SPACE = "[ \\t\\n\\x0B\\f\\r]";

	private static final String EMAIL_BODY = "[^<>@" + ASCII_SPACE + "]+@[^<>@" + ASCII_SPACE + "]+\\.[A-Za-z]{2,}";

	/** Python {@code _CONTACT} compiled with {@code re.ASCII}. */
	private static final Pattern CONTACT = Pattern
		.compile("\\A(?:(?<email>" + EMAIL_BODY + ")|[^<>\n]+ <(?<namedEmail>" + EMAIL_BODY + ")>)\\z");

	/** Python {@code _FIELDS}. */
	private static final Set<String> FIELDS = Set.of("pic", "email");

	/**
	 * Python {@code FRONTMATTER_PATTERN} (same shape as {@code Frontmatter}'s private
	 * copy).
	 */
	private static final Pattern FRONTMATTER_PATTERN = Pattern.compile(
			"^\\ufeff?---[^\\S\\r\\n]*\\r?\\n(.*?)\\r?\\n---[^\\S\\r\\n]*(?=\\r?\\n|\\z)(?:\\r?\\n)?(.*)",
			Pattern.DOTALL);

	private static final int MAX_FRONTMATTER_CHARS = 65_536;

	private PiiOwnership() {
	}

	static Map<Integer, List<int[]>> ownershipEmailSpans(Path filePath, String content) {
		Map<Integer, List<int[]>> spans = new LinkedHashMap<>();
		if (!Constants.SKILL_MANIFEST_VARIANTS.contains(filePath.getFileName().toString())) {
			return spans;
		}
		Matcher frontmatter = FRONTMATTER_PATTERN.matcher(content);
		if (!frontmatter.lookingAt() || frontmatter.group(1).length() > MAX_FRONTMATTER_CHARS) {
			return spans;
		}
		String raw = frontmatter.group(1);

		Yaml yaml = new Yaml(new SafeConstructor(duplicateTolerantOptions()));
		try {
			yaml.load(raw);
			for (Event event : yaml.parse(new StringReader(raw))) {
				if (event instanceof AliasEvent || hasAnchor(event)) {
					return spans;
				}
			}
			Node root = yaml.compose(new StringReader(raw));
			if (!(root instanceof MappingNode mapping)) {
				return spans;
			}
			if (hasDuplicateMappingKey(root)) {
				return spans;
			}
			for (NodeTuple entry : mapping.getValue()) {
				Node key = entry.getKeyNode();
				Node metadata = entry.getValueNode();
				if (!(key instanceof ScalarNode keyScalar) || !"metadata".equals(keyScalar.getValue())
						|| !(metadata instanceof MappingNode metadataMapping)) {
					continue;
				}
				for (NodeTuple field : metadataMapping.getValue()) {
					appendContactSpan(spans, raw, field);
				}
			}
		}
		catch (RuntimeException | StackOverflowError ex) {
			// StructuredDataError / YAMLError / RecursionError upstream: no ownership
			// claim.
			return spans;
		}
		return spans;
	}

	private static void appendContactSpan(Map<Integer, List<int[]>> spans, String raw, NodeTuple field) {
		if (!(field.getKeyNode() instanceof ScalarNode fieldScalar) || !FIELDS.contains(fieldScalar.getValue())
				|| !(field.getValueNode() instanceof ScalarNode value) || !Tag.STR.equals(value.getTag())
				|| isMultilineStyle(value.getScalarStyle())
				|| value.getStartMark().getLine() != value.getEndMark().getLine()) {
			return;
		}
		Matcher contact = CONTACT.matcher(value.getValue());
		if (!contact.matches()) {
			return;
		}
		Mark start = value.getStartMark();
		Mark end = value.getEndMark();
		String email = (contact.group("email") != null) ? contact.group("email") : contact.group("namedEmail");
		// Python slices the scalar's *source* text, quotes included: the column of
		// the opening quote is what the offset is added to, so the value text
		// (quotes stripped, escapes decoded) would place the span a character early.
		String source = raw.substring(start.getIndex(), end.getIndex());
		int offset = source.indexOf(email);
		if (offset >= 0) {
			int line = start.getLine() + 2; // YAML source begins on file line 2
			int from = start.getColumn() + offset;
			spans.computeIfAbsent(line, (ignored) -> new ArrayList<>()).add(new int[] { from, from + email.length() });
		}
	}

	// A repeated or non-scalar key makes the mapping ambiguous, so no ownership is
	// claimed.
	private static boolean hasDuplicateMappingKey(Node node) {
		if (node instanceof SequenceNode sequence) {
			for (Node child : sequence.getValue()) {
				if (hasDuplicateMappingKey(child)) {
					return true;
				}
			}
			return false;
		}
		if (!(node instanceof MappingNode mapping)) {
			return false;
		}
		Set<String> seen = new HashSet<>();
		for (NodeTuple entry : mapping.getValue()) {
			Node key = entry.getKeyNode();
			if (!(key instanceof ScalarNode keyScalar)) {
				return true; // Python: unhashable key, a constructor error
			}
			if (Tag.MERGE.equals(keyScalar.getTag())) {
				continue;
			}
			if (!seen.add(keyScalar.getValue())) {
				return true;
			}
			if (hasDuplicateMappingKey(entry.getValueNode())) {
				return true;
			}
		}
		return false;
	}

	private static boolean hasAnchor(Event event) {
		return event instanceof NodeEvent nodeEvent && nodeEvent.getAnchor() != null
				&& !nodeEvent.getAnchor().isEmpty();
	}

	private static boolean isMultilineStyle(org.yaml.snakeyaml.DumperOptions.ScalarStyle style) {
		return style == org.yaml.snakeyaml.DumperOptions.ScalarStyle.LITERAL
				|| style == org.yaml.snakeyaml.DumperOptions.ScalarStyle.FOLDED;
	}

	private static LoaderOptions duplicateTolerantOptions() {
		LoaderOptions options = new LoaderOptions();
		options.setAllowDuplicateKeys(true);
		return options;
	}

}
