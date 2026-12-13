/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.evaluator.validator;

import java.io.StringReader;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.events.Event;
import org.yaml.snakeyaml.events.ScalarEvent;

// Per-language comment-line model for the PII scan: comment lines are skipped, string literals are not.
final class PiiCommentLines {

	/** Python {@code _HEREDOC_OPEN}. */
	private static final Pattern HEREDOC_OPEN = Pattern
		.compile("<<-?(?!<)\\s*(?:'([^']+)'|\"([^\"]+)\"|\\\\?([A-Za-z_][A-Za-z0-9_]*))");

	private static final Pattern FENCE_OPEN = Pattern.compile("\\A( ?{0,3})(`{3,}|~{3,})(.*)\\z");

	private static final Set<String> PYTHON_FENCE_LANGS = Set.of("python", "py", "python3");

	private static final Set<String> YAML_FENCE_LANGS = Set.of("yaml", "yml");

	private static final Set<String> SHELL_FENCE_LANGS = Set.of("sh", "bash", "shell", "zsh");

	private PiiCommentLines() {
	}

	static Set<Integer> commentLineNumbers(Path filePath, List<String> lines) {
		String name = filePath.getFileName().toString().toLowerCase(Locale.ROOT);
		int dot = name.lastIndexOf('.');
		String suffix = (dot < 0) ? "" : name.substring(dot);
		switch (suffix) {
			case ".py" -> {
				return pythonCommentLineNumbers(lines);
			}
			case ".yaml", ".yml" -> {
				return yamlCommentLineNumbers(lines);
			}
			case ".sh" -> {
				return shellCommentLineNumbers(lines);
			}
			case ".md", ".mdc", ".markdown" -> {
				return markdownCommentLineNumbers(lines);
			}
			default -> {
				return leadingHashOrSlashCommentLines(lines);
			}
		}
	}

	static Set<Integer> leadingHashOrSlashCommentLines(List<String> lines) {
		Set<Integer> out = new LinkedHashSet<>();
		for (int i = 0; i < lines.size(); i++) {
			String stripped = lines.get(i).strip();
			if (stripped.startsWith("#") || stripped.startsWith("//")) {
				out.add(i + 1);
			}
		}
		return out;
	}

	private static Set<Integer> shiftLineNumbers(Set<Integer> lineNumbers, int offset) {
		Set<Integer> out = new LinkedHashSet<>();
		for (int number : lineNumbers) {
			out.add(number + offset);
		}
		return out;
	}

	static Set<Integer> pythonCommentLineNumbers(List<String> lines) {
		Set<Integer> skip = new LinkedHashSet<>();
		// 0 = code, 1 = in """ string, 2 = in ''' string
		int openQuote = 0;
		int depth = 0;
		for (int index = 0; index < lines.size(); index++) {
			String line = lines.get(index);
			// Inside an open docstring a leading hash is prose, not a comment token.
			if (openQuote == 0 && line.stripLeading().startsWith("#")) {
				skip.add(index + 1);
			}
			int i = 0;
			if (openQuote != 0) {
				int closed = consumeTriple(line, 0, openQuote);
				if (closed < 0) {
					continue; // the whole line is string content
				}
				openQuote = 0;
				i = closed;
			}
			while (i < line.length()) {
				char c = line.charAt(i);
				if (c == '#') {
					break; // the rest of the line is a comment
				}
				if (c == '\'' || c == '"') {
					if (line.startsWith(String.valueOf(c).repeat(3), i)) {
						int end = consumeTriple(line, i + 3, (c == '"') ? 1 : 2);
						if (end < 0) {
							openQuote = (c == '"') ? 1 : 2;
							break; // unterminated for now: the rest of the line is string
						}
						i = end;
						continue;
					}
					i = consumeQuoted(line, i);
					if (i < 0) {
						// Python's tokenizer raises here; treat the rest as string.
						i = line.length();
						break;
					}
					continue;
				}
				if (c == '(' || c == '[' || c == '{') {
					depth++;
				}
				else if (c == ')' || c == ']' || c == '}') {
					depth--;
				}
				i++;
			}
		}
		if (openQuote != 0 || depth > 0) {
			// TokenError / IndentationError fallback in the Python version.
			return leadingHashOrSlashCommentLines(lines);
		}
		return skip;
	}

	private static int consumeTriple(String line, int from, int kind) {
		String marker = (kind == 1) ? "\"\"\"" : "'''";
		int i = from;
		while (i < line.length()) {
			if (line.charAt(i) == '\\') {
				i += 2;
				continue;
			}
			if (line.startsWith(marker, i)) {
				return i + 3;
			}
			i++;
		}
		return -1;
	}

	private static int consumeQuoted(String line, int from) {
		char quote = line.charAt(from);
		int i = from + 1;
		while (i < line.length()) {
			char c = line.charAt(i);
			if (c == '\\') {
				i += 2;
				continue;
			}
			if (c == quote) {
				return i + 1;
			}
			if (c == '\n') {
				return -1;
			}
			i++;
		}
		return -1;
	}

	static Set<Integer> yamlScalarContentLines(String source) {
		try {
			Set<Integer> covered = new LinkedHashSet<>();
			Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
			for (Event event : yaml.parse(new StringReader(source))) {
				if (!(event instanceof ScalarEvent scalar)) {
					continue;
				}
				int start = scalar.getStartMark().getLine();
				int end = scalar.getEndMark().getLine() - ((scalar.getEndMark().getColumn() == 0) ? 1 : 0);
				for (int index = start; index <= Math.max(start, end); index++) {
					covered.add(index + 1);
				}
			}
			return covered;
		}
		catch (RuntimeException | StackOverflowError ex) {
			return null;
		}
	}

	static Set<Integer> yamlCommentLineNumbers(List<String> lines) {
		Set<Integer> covered = yamlScalarContentLines(String.join("\n", lines));
		Set<Integer> out = new LinkedHashSet<>();
		if (covered == null) {
			return out;
		}
		for (int i = 0; i < lines.size(); i++) {
			if (lines.get(i).stripLeading().startsWith("#") && !covered.contains(i + 1)) {
				out.add(i + 1);
			}
		}
		return out;
	}

	static Set<Integer> shellCommentLineNumbers(List<String> lines) {
		Set<Integer> skip = new LinkedHashSet<>();
		String delimiter = null;
		boolean stripTabs = false;
		for (int index = 0; index < lines.size(); index++) {
			String line = lines.get(index);
			if (delimiter != null) {
				String candidate = rstripNewlines(line);
				if (stripTabs) {
					candidate = candidate.replaceAll("^\t+", "");
				}
				if (candidate.equals(delimiter)) {
					delimiter = null;
				}
				continue;
			}
			if (line.stripLeading().startsWith("#")) {
				skip.add(index + 1);
				continue;
			}
			Matcher opened = HEREDOC_OPEN.matcher(line);
			if (opened.find()) {
				delimiter = firstNonNull(opened.group(1), opened.group(2), opened.group(3));
				stripTabs = opened.group().contains("<<-");
			}
		}
		return skip;
	}

	private static String fenceLanguage(String info) {
		String trimmed = info.strip();
		if (trimmed.isEmpty()) {
			return "";
		}
		String token = trimmed.split("\\s+")[0];
		return token.replaceAll("^[{.]+", "").replaceAll("[}.]+$", "").toLowerCase(Locale.ROOT);
	}

	private static boolean isClosingFence(String line, String marker) {
		String stripped = line.strip();
		if (stripped.length() < marker.length()) {
			return false;
		}
		char only = marker.charAt(0);
		return stripped.chars().allMatch((c) -> c == only);
	}

	private static Set<Integer> commentsForLanguage(String language, List<String> lines) {
		if (PYTHON_FENCE_LANGS.contains(language)) {
			return pythonCommentLineNumbers(lines);
		}
		if (YAML_FENCE_LANGS.contains(language)) {
			return yamlCommentLineNumbers(lines);
		}
		if (SHELL_FENCE_LANGS.contains(language)) {
			return shellCommentLineNumbers(lines);
		}
		return leadingHashOrSlashCommentLines(lines);
	}

	private static Integer markdownFrontmatterEnd(List<String> lines) {
		if (lines.isEmpty() || !lines.get(0).strip().equals("---")) {
			return null;
		}
		for (int index = 1; index < lines.size(); index++) {
			if (lines.get(index).strip().equals("---")) {
				return index;
			}
		}
		return null;
	}

	private static Set<Integer> markdownFenceCommentLineNumbers(List<String> lines, int start) {
		Set<Integer> skip = new LinkedHashSet<>();
		int index = start;
		while (index < lines.size()) {
			Matcher match = FENCE_OPEN.matcher(lines.get(index));
			if (!match.matches()) {
				index++;
				continue;
			}
			String marker = match.group(2);
			String language = fenceLanguage(match.group(3));
			int bodyStart = index + 1;
			int bodyEnd = bodyStart;
			while (bodyEnd < lines.size() && !isClosingFence(lines.get(bodyEnd), marker)) {
				bodyEnd++;
			}
			skip.addAll(shiftLineNumbers(commentsForLanguage(language, lines.subList(bodyStart, bodyEnd)), bodyStart));
			index = bodyEnd + 1;
		}
		return skip;
	}

	static Set<Integer> markdownCommentLineNumbers(List<String> lines) {
		Set<Integer> skip = new LinkedHashSet<>();
		int bodyAt = 0;
		Integer fmEnd = markdownFrontmatterEnd(lines);
		if (fmEnd != null) {
			skip.addAll(shiftLineNumbers(yamlCommentLineNumbers(lines.subList(1, fmEnd)), 1));
			bodyAt = fmEnd + 1;
		}
		skip.addAll(markdownFenceCommentLineNumbers(lines, bodyAt));
		return skip;
	}

	private static String rstripNewlines(String value) {
		int end = value.length();
		while (end > 0 && (value.charAt(end - 1) == '\r' || value.charAt(end - 1) == '\n')) {
			end--;
		}
		return value.substring(0, end);
	}

	private static String firstNonNull(String... values) {
		for (String value : values) {
			if (value != null) {
				return value;
			}
		}
		return null;
	}

}
