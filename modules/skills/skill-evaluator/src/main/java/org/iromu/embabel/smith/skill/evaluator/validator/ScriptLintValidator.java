/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.evaluator.validator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.iromu.embabel.smith.skill.evaluator.model.Finding;
import org.iromu.embabel.smith.skill.evaluator.model.Severity;
import org.iromu.embabel.smith.skill.evaluator.model.ValidationResult;
import org.iromu.embabel.smith.skill.evaluator.util.Constants;

public class ScriptLintValidator extends ValidatorBase {

	/**
	 * Numeric literals that are not magic, compared by value as Python's {@code in} does.
	 */
	private static final Set<Double> SAFE_CONSTANTS = Set.of(0.0, 1.0, -1.0, 2.0);

	/** Substrings upstream accepts as evidence of input validation. */
	private static final List<String> INPUT_VALIDATION_PATTERNS = List.of("if len(sys.argv)", "argparse", "click",
			"typer", "ValueError", "raise");

	/**
	 * Words that open one level of control-flow nesting, mirroring
	 * {@code _NESTING_NODES}.
	 */
	private static final Set<String> NESTING_KEYWORDS = Set.of("if", "for", "while", "try", "with");

	/** Words that continue a sibling block at the same depth as their opener. */
	private static final Set<String> SIBLING_KEYWORDS = Set.of("else", "except", "finally");

	private static final Pattern NUMBER_LITERAL = Pattern
		.compile("(?<![\\w.])(?:0[xX][0-9a-fA-F_]+|0[bB][01_]+|0[oO][0-7_]+"
				+ "|(?:\\d[\\d_]*\\.?[\\d_]*(?:[eE][+-]?\\d+)?|\\.\\d[\\d_]*)(?![\\w.]))");

	@Override
	public String getName() {
		return "Script Lint (Advisory)";
	}

	@Override
	public String getDescription() {
		return "AST-based code quality checks for skill scripts";
	}

	@Override
	public ValidationResult validate(Path skillPath) {
		if (isSkillDirectory(skillPath)) {
			return lintSkill(skillPath);
		}
		return lintFolder(skillPath);
	}

	ValidationResult lintFolder(Path root) {
		List<Path> skillDirs = findAllSkills(root);
		ValidationResult result = newResult();
		if (skillDirs.isEmpty()) {
			result.addSuccess("lint", "No skills found to lint");
			return result;
		}
		for (Path skillDir : skillDirs) {
			result.mergeWithPrefix(lintSkill(skillDir), skillDir.getFileName().toString());
		}
		return result;
	}

	ValidationResult lintSkill(Path skillPath) {
		ValidationResult result = newResult();
		List<Path> pyFiles = new ArrayList<>();
		List<Path> nodeFiles = new ArrayList<>();
		for (String dirname : Constants.EXECUTABLE_SKILL_DIRS) {
			Path directory = skillPath.resolve(dirname);
			if (Files.isDirectory(directory)) {
				pyFiles.addAll(glob(directory, Constants.PYTHON_SCRIPT_PATTERNS));
				nodeFiles.addAll(glob(directory, Constants.NODE_SCRIPT_PATTERNS));
			}
		}
		String notLinted = nodeFiles.size() + " Node script(s) not linted (script lint parses Python only)";
		String suffix = nodeFiles.isEmpty() ? "" : "; " + notLinted;

		if (pyFiles.isEmpty()) {
			boolean anyExecutableDir = Constants.EXECUTABLE_SKILL_DIRS.stream()
				.anyMatch((dirname) -> Files.isDirectory(skillPath.resolve(dirname)));
			if (!anyExecutableDir) {
				result.addSuccess("lint", "No scripts/ or tools/ directory found");
			}
			else {
				result.addSuccess("lint", "No Python scripts found in scripts/ or tools/" + suffix);
			}
			return result;
		}

		for (Path script : pyFiles) {
			lintScript(script, result);
		}

		if (result.getFindings().isEmpty()) {
			result.addSuccess("lint", "All " + pyFiles.size() + " script(s) passed lint checks" + suffix);
		}
		else if (!nodeFiles.isEmpty()) {
			// The findings carry the verdict. Keep the Node note as an informational
			// finding: unlike a message it survives folder aggregation and the JSON
			// report, and it does not count as another completed check.
			result.addFinding(new Finding("SCRIPT_LINT", Severity.INFO, "node_scripts_not_linted", notLinted,
					nodeFiles.get(0).getParent().getFileName().toString()));
		}
		return result;
	}

	void lintScript(Path script, ValidationResult result) {
		String content;
		try {
			// readString, not Frontmatter.readUtf8: upstream reads utf-8 without
			// stripping a BOM, so the byte-order mark stays in the text it parses.
			content = Files.readString(script);
		}
		catch (IOException | RuntimeException ex) {
			result.addFinding(new Finding("SCRIPT_LINT", Severity.MEDIUM, "read_error",
					"Cannot read file: " + ((ex.getMessage() == null) ? ex.toString() : ex.getMessage()),
					String.valueOf(script)));
			return;
		}

		PythonSyntax.Model model = PythonSyntax.model(content);
		if (model.syntaxError) {
			// Upstream returns silently when ast.parse raises SyntaxError.
			return;
		}

		String fname = script.getFileName().toString();

		if (countFunctions(model) == 0) {
			result.addFinding(new Finding("SCRIPT_LINT", Severity.MEDIUM, "flat_script",
					fname + " has no function definitions (flat script)", String.valueOf(script), null, null,
					"Wrap logic in functions for maintainability and testability", null));
		}

		int depth = nestingDepth(model);
		if (depth > Constants.SCRIPT_LINT_MAX_NESTING) {
			result.addFinding(new Finding("SCRIPT_LINT", Severity.MEDIUM, "deep_nesting",
					fname + " has deeply nested code (depth " + depth + ", max " + Constants.SCRIPT_LINT_MAX_NESTING
							+ ")",
					String.valueOf(script), null, null, "Refactor into smaller functions to reduce complexity", null));
		}

		if (hasMagicNumbers(model)) {
			result
				.addFinding(new Finding("SCRIPT_LINT", Severity.LOW, "magic_numbers", fname + " contains magic numbers",
						String.valueOf(script), null, null, "Extract magic numbers to named constants", null));
		}

		if (!content.startsWith("#!")) {
			result
				.addFinding(new Finding("SCRIPT_LINT", Severity.LOW, "missing_shebang", fname + " missing shebang line",
						String.valueOf(script), null, null, "Add: #!/usr/bin/env python3", null));
		}

		if (!hasInputValidation(content)) {
			result.addFinding(new Finding("SCRIPT_LINT", Severity.LOW, "no_input_validation",
					fname + " may lack input validation", String.valueOf(script), null, null,
					"Add argument checks and raise descriptive errors", null));
		}
	}

	static int countFunctions(PythonSyntax.Model model) {
		int count = 0;
		for (PythonSyntax.CodeLine line : model.lines) {
			String first = PythonSyntax.firstWord(line.code);
			if ("def".equals(first) || ("async".equals(first) && "def".equals(PythonSyntax.secondWord(line.code)))) {
				count++;
			}
		}
		return count;
	}

	static int nestingDepth(PythonSyntax.Model model) {
		int maxDepth = 0;
		// Enclosing blocks: their indent column and the control depth inside them.
		List<Frame> stack = new ArrayList<>();
		for (PythonSyntax.CodeLine line : model.lines) {
			if (line.continuation) {
				continue;
			}
			Frame poppedSame = null;
			while (!stack.isEmpty() && stack.get(stack.size() - 1).indent >= line.indent) {
				Frame popped = stack.remove(stack.size() - 1);
				if (popped.indent == line.indent && popped.control) {
					poppedSame = popped;
				}
			}
			int enclosing = stack.isEmpty() ? 0 : stack.get(stack.size() - 1).depth;
			String first = PythonSyntax.firstWord(line.code);
			boolean control = isControlOpener(line, first);
			int depth;
			if (!control) {
				depth = enclosing;
			}
			else if (poppedSame != null && isSibling(first)) {
				// else/except/finally continue their sibling block; elif nests an If
				// in the orelse of the previous one, which costs a level upstream.
				depth = poppedSame.depth + ("elif".equals(first) ? 1 : 0);
			}
			else {
				depth = enclosing + 1;
			}
			if (control) {
				maxDepth = Math.max(maxDepth, depth);
			}
			stack.add(new Frame(line.indent, depth, control));
		}
		return maxDepth;
	}

	private static boolean isControlOpener(PythonSyntax.CodeLine line, String first) {
		if (NESTING_KEYWORDS.contains(first)) {
			return true;
		}
		if ("async".equals(first)) {
			String second = PythonSyntax.secondWord(line.code);
			return "for".equals(second) || "with".equals(second);
		}
		return isSibling(first);
	}

	private static boolean isSibling(String first) {
		return SIBLING_KEYWORDS.contains(first) || "elif".equals(first);
	}

	static boolean hasMagicNumbers(PythonSyntax.Model model) {
		for (PythonSyntax.CodeLine line : model.lines) {
			Matcher matcher = NUMBER_LITERAL.matcher(line.code);
			while (matcher.find()) {
				Double value = parseNumber(matcher.group());
				// Upstream reads the Constant, so a unary minus never reaches the
				// membership test: -1 is Constant(1) there, and safe constants match
				// by numeric equality (1.0 == 1, 2.0 == 2).
				if (value != null && !SAFE_CONSTANTS.contains(Math.abs(value))) {
					return true;
				}
			}
		}
		return false;
	}

	private static Double parseNumber(String literal) {
		String text = literal.replace("_", "");
		try {
			String lower = text.toLowerCase(java.util.Locale.ROOT);
			if (lower.startsWith("0x")) {
				return (double) Long.parseLong(lower.substring(2), 16);
			}
			if (lower.startsWith("0b")) {
				return (double) Long.parseLong(lower.substring(2), 2);
			}
			if (lower.startsWith("0o")) {
				return (double) Long.parseLong(lower.substring(2), 8);
			}
			return Double.valueOf(text);
		}
		catch (NumberFormatException ex) {
			return null;
		}
	}

	static boolean hasInputValidation(String content) {
		return INPUT_VALIDATION_PATTERNS.stream().anyMatch(content::contains);
	}

	private ValidationResult newResult() {
		ValidationResult result = new ValidationResult();
		result.setValidatorName("SCRIPT_LINT");
		result.setValidatorDescription(getDescription());
		return result;
	}

	private static List<Path> glob(Path directory, List<String> patterns) {
		List<Path> out = new ArrayList<>();
		try (Stream<Path> children = Files.list(directory)) {
			for (Path child : children.toList()) {
				String name = child.getFileName().toString();
				// Upstream uses Path.glob, which — unlike the glob module — does match
				// dotfiles, and which yields directories too; reading one then raises and
				// is reported as read_error. Neither entry is filtered out here to keep
				// that.
				if (patterns.stream().anyMatch((pattern) -> matchesGlob(name, pattern))) {
					out.add(child);
				}
			}
		}
		catch (IOException ignored) {
			return List.of();
		}
		out.sort(Comparator.comparing(Path::toString));
		return out;
	}

	private static boolean matchesGlob(String name, String pattern) {
		if (!pattern.startsWith("*.")) {
			return name.equals(pattern);
		}
		return name.length() > pattern.length() - 1 && name.endsWith(pattern.substring(1));
	}

	/** One entry of the indentation stack used by {@link #nestingDepth}. */
	private record Frame(int indent, int depth, boolean control) {
	}

}
