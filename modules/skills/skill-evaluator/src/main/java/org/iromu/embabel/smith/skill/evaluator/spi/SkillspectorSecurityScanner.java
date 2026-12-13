/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.evaluator.spi;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import org.iromu.embabel.smith.skill.evaluator.model.Finding;
import org.iromu.embabel.smith.skill.evaluator.model.Severity;
import org.iromu.embabel.smith.skill.evaluator.model.ValidationResult;
import org.iromu.embabel.smith.skill.evaluator.util.ToolRunner;

public final class SkillspectorSecurityScanner implements SecurityScanner {

	/** Tool name as upstream's tool registry knows it. */
	public static final String TOOL_NAME = "skillspector";

	/** Upstream {@code _DEFAULT_SKILLSPECTOR_TIMEOUT_SECONDS}. */
	public static final int DEFAULT_TIMEOUT_SECONDS = 1200;

	/** Upstream {@code _SKILLSPECTOR_TIMEOUT_ENV}. */
	public static final String TIMEOUT_ENV_VAR = "SKILLEVALUATOR_SKILLSPECTOR_TIMEOUT_SECONDS";

	/**
	 * Upstream {@code _SKILLSPECTOR_POLICY_EXIT_CODES}: clean scan and findings-present
	 * scan.
	 */
	static final List<Integer> POLICY_EXIT_CODES = List.of(0, 1);

	/**
	 * Upstream {@code get_install_hint("skillspector")}: the wheel URL pinned by
	 * {@code utils/scanner_install.py} (SkillSpector 2.13.4 at the revision this port
	 * follows).
	 */
	static final String INSTALL_HINT = "Install with: uv tool install https://github.com/NVIDIA/SkillSpector/releases/download/"
			+ "v2.13.4/skillspector-2.13.4-py3-none-any.whl";

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@Override
	public String getName() {
		return TOOL_NAME;
	}

	@Override
	public boolean isAvailable() {
		return ToolRunner.isAvailable(TOOL_NAME);
	}

	@Override
	public ValidationResult scanSecurity(Path skillPath) {
		ValidationResult result = new ValidationResult();

		if (!isAvailable()) {
			result.addWarning("skillspector not installed - skipping security scan. " + INSTALL_HINT);
			result.markScanIncomplete(TOOL_NAME);
			return result;
		}

		Path scanRoot = skillPath.toAbsolutePath();
		List<String> command = List.of(TOOL_NAME, "scan", scanRoot.toString(), "--format", "json", "--no-llm");
		ToolRunner.ToolResult toolResult = ToolRunner.run(command, null, timeoutSeconds());

		if (!POLICY_EXIT_CODES.contains(toolResult.exitCode())) {
			result.addError("skillspector failed with unexpected exit code " + toolResult.exitCode()
					+ ": scanner diagnostics were redacted");
			result.markScanIncomplete(TOOL_NAME);
			return result;
		}

		JsonNode data = parseJson(toolResult.stdout());
		if (data == null) {
			result.addError("skillspector did not return valid JSON (exit code " + toolResult.exitCode()
					+ "); security scan did not complete");
			result.markScanIncomplete(TOOL_NAME);
			return result;
		}
		if (!data.isObject()) {
			result.addError("skillspector JSON output was not an object; security scan did not complete");
			result.markScanIncomplete(TOOL_NAME);
			return result;
		}
		result.recordScanner(TOOL_NAME, reportVersion(data));

		convertIssues(data, result);
		return result;
	}

	private void convertIssues(JsonNode data, ValidationResult result) {
		int issueCount = 0;
		boolean hasCriticalOrHigh = false;
		for (JsonNode issue : iterable(data.get("issues"))) {
			if (!issue.isObject()) {
				continue;
			}
			issueCount++;
			Finding finding = toFinding(issue);
			boolean isError = finding.getSeverity() == Severity.CRITICAL || finding.getSeverity() == Severity.HIGH;
			hasCriticalOrHigh |= isError;
			result.addStructuredFinding(finding, isError);
		}

		Integer reportedScore = riskScore(data);
		if (reportedScore != null && reportedScore > 50) {
			String severity = text(object(data.get("risk_assessment")), "severity", "UNKNOWN");
			result.addMessage("skillspector risk score: " + reportedScore + "/100 (" + severity + ")");
		}
		if (reportedScore != null && reportedScore > 50 && !hasCriticalOrHigh) {
			// The aggregate score alone fails the gate, so a skill whose findings
			// are each individually advisory cannot slip through.
			result.addStructuredFinding(new Finding("SECURITY", Severity.HIGH, "skillspector_risk_score",
					"SkillSpector aggregate risk score " + reportedScore + "/100 exceeds the policy threshold",
					skillSource(data), null, null, "Review and resolve the contributing security findings", null),
					true);
			hasCriticalOrHigh = true;
		}

		summarize(issueCount, hasCriticalOrHigh, result);
	}

	static Finding toFinding(JsonNode issue) {
		String severity = text(issue, "severity", "UNKNOWN").toUpperCase(Locale.ROOT);
		String explanation = text(issue, "explanation", "");
		String remediation = text(issue, "remediation", "");
		String suggestion = (explanation + " " + remediation).strip();
		String codeSnippet = text(issue, "code_snippet", "");
		String pattern = text(issue, "pattern", "Unknown");
		String category = text(issue, "category", "");
		String findingText = text(issue, "finding", "");

		JsonNode location = object(issue.get("location"));
		// Python returns ("unknown", None) for a missing or non-dict location; object()
		// already folds the non-dict case into a missing node, which reads as absent.
		String filePath = text(location, "file", "unknown");
		Integer lineNumber = firstInt(location, "start_line", "line");

		return new Finding("SECURITY", Severity.fromString(severity), pattern + " (" + text(issue, "id", "?") + ")",
				buildIssueMessage(category, findingText, explanation, pattern), filePath, lineNumber,
				codeSnippet.isEmpty() ? null : truncate(codeSnippet, 200), suggestion.isEmpty() ? null : suggestion,
				issueMetadata(issue));
	}

	static Map<String, Object> issueMetadata(JsonNode issue) {
		Map<String, Object> metadata = new LinkedHashMap<>();
		JsonNode confidence = issue.get("confidence");
		if (confidence != null && !confidence.isNull()) {
			metadata.put("skillspector_confidence", toJavaValue(confidence));
		}
		String intent = text(issue, "intent", "");
		if (!intent.isEmpty()) {
			metadata.put("intent", intent);
		}
		return metadata;
	}

	static String buildIssueMessage(String category, String findingText, String explanation, String patternName) {
		if (!findingText.isEmpty()) {
			return category.isEmpty() ? findingText : category + ": " + findingText;
		}
		if (!explanation.isEmpty()) {
			String clipped = truncate(explanation, 120);
			return category.isEmpty() ? clipped : category + ": " + clipped;
		}
		return patternName;
	}

	private static void summarize(int issueCount, boolean hasCriticalOrHigh, ValidationResult result) {
		if (issueCount == 0) {
			result.addSuccess(TOOL_NAME, "No security vulnerabilities detected (secrets, API keys, credentials)");
		}
		else if (hasCriticalOrHigh) {
			result.addMessage("skillspector found " + issueCount + " issue(s) including critical/high severity");
		}
		else {
			result.addSuccess(TOOL_NAME,
					"Security scan completed - " + issueCount + " advisory finding(s) (no critical/high issues)",
					Map.of("issue_count", issueCount));
		}
	}

	static long timeoutSeconds() {
		String raw = System.getenv(TIMEOUT_ENV_VAR);
		if (raw != null) {
			try {
				long parsed = Long.parseLong(raw.strip());
				if (parsed > 0) {
					return parsed;
				}
			}
			catch (NumberFormatException ignored) {
				// Falls through to the default, as upstream's logger warning notes.
			}
		}
		return DEFAULT_TIMEOUT_SECONDS;
	}

	private static JsonNode parseJson(String stdout) {
		if (stdout == null || stdout.isBlank()) {
			return null;
		}
		try {
			return MAPPER.readTree(stdout);
		}
		catch (JsonProcessingException ex) {
			return null;
		}
	}

	private static String reportVersion(JsonNode data) {
		JsonNode version = object(data.get("metadata")).get("skillspector_version");
		return (version == null || version.isNull() || version.asText().isEmpty()) ? null : version.asText();
	}

	private static Integer riskScore(JsonNode data) {
		JsonNode assessment = object(data.get("risk_assessment"));
		JsonNode score = assessment.get("score");
		return (score != null && score.isNumber()) ? score.asInt() : null;
	}

	private static String skillSource(JsonNode data) {
		String source = text(object(data.get("skill")), "source", "");
		return source.isEmpty() ? "SKILL.md" : source;
	}

	// Python's "x or default": a falsy value takes the fallback, not just a missing key.
	private static String text(JsonNode node, String key, String fallback) {
		JsonNode value = node.get(key);
		return (value == null || falsy(value)) ? fallback : value.isTextual() ? value.asText() : value.toString();
	}

	private static boolean falsy(JsonNode value) {
		if (value.isNull() || value.isBoolean() && !value.asBoolean()) {
			return true;
		}
		if (value.isNumber()) {
			return value.asDouble() == 0.0;
		}
		return value.isTextual() ? value.textValue().isEmpty() : value.isContainerNode() && value.isEmpty();
	}

	private static Integer firstInt(JsonNode node, String first, String second) {
		for (String key : List.of(first, second)) {
			JsonNode value = node.get(key);
			if (value != null && value.isNumber() && value.asInt() != 0) {
				return value.asInt();
			}
		}
		return null;
	}

	private static Object toJavaValue(JsonNode node) {
		if (node.isBoolean()) {
			return node.asBoolean();
		}
		if (node.isNumber()) {
			return node.isIntegralNumber() ? (Object) node.asLong() : (Object) node.asDouble();
		}
		return node.asText();
	}

	private static JsonNode object(JsonNode node) {
		return (node == null || !node.isObject()) ? MissingNode.getInstance() : node;
	}

	private static Iterable<JsonNode> iterable(JsonNode node) {
		return (node != null && node.isArray()) ? node : List.of();
	}

	static String truncate(String value, int maxCodePoints) {
		int count = value.codePointCount(0, value.length());
		return (count <= maxCodePoints) ? value : value.substring(0, value.offsetByCodePoints(0, maxCodePoints));
	}

}
