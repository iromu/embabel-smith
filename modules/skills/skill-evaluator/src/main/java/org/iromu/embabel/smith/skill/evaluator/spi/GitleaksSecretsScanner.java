/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.evaluator.spi;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

import org.iromu.embabel.smith.skill.evaluator.model.Finding;
import org.iromu.embabel.smith.skill.evaluator.model.Severity;
import org.iromu.embabel.smith.skill.evaluator.model.ValidationResult;
import org.iromu.embabel.smith.skill.evaluator.util.Constants;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

public final class GitleaksSecretsScanner implements SecretsScanner {

	/** Scanner name recorded via {@code ValidationResult.recordScanner}. */
	public static final String SCANNER_NAME = "gitleaks";

	/**
	 * Gitleaks normally uses exit 1 for both findings and operational errors. Every
	 * invocation overrides the findings code so those states are distinct.
	 */
	public static final int GITLEAKS_FINDINGS_EXIT_CODE = 10;

	/** Python {@code SecretsValidator._NVIDIA_RULES}, verbatim. */
	static final String NVIDIA_RULES = "\n" + "[[rules]]\n" + "id = \"nvidia-ngc-api-key\"\n"
			+ "description = \"NVIDIA NGC API Key\"\n" + "regex = '''\\$oauthtoken:\\S{84}'''\n"
			+ "tags = [\"nvidia\", \"ngc\", \"api-key\"]\n" + "\n" + "[[rules]]\n" + "id = \"nvidia-api-key\"\n"
			+ "description = \"NVIDIA API Key\"\n" + "regex = '''nvapi-[A-Za-z0-9_-]{40,}'''\n"
			+ "tags = [\"nvidia\", \"api-key\"]\n";

	/**
	 * Python {@code _create_gitleaks_config}: everything before the artifact-dir path
	 * list.
	 */
	static final String ALLOWLIST_HEAD = "\n" + "[extend]\n" + "useDefault = true\n" + "\n" + "[allowlist]\n"
			+ "description = \"SkillEvaluator allowlist\"\n" + "paths = [\n"
			+ "    '''(^|/)(tests?|examples?|fixtures?|mocks?)(/|$)''',\n";

	/**
	 * Python {@code _create_gitleaks_config}: everything after the artifact-dir path
	 * list.
	 */
	static final String ALLOWLIST_TAIL = "\n" + "]\n" + "regexes = [\n" + "    '''YOUR_.*_HERE''',\n"
			+ "    '''INSERT_.*_HERE''',\n" + "    '''PLACEHOLDER''',\n" + "    '''example\\.com''',\n"
			+ "    '''test\\.nvidia\\.com''',\n" + "    '''dummy''',\n" + "    '''fake''',\n" + "]\n" + "\n";

	/**
	 * Python {@code SecretsValidator._SEVERITY_KEYWORDS}: iteration order is significant.
	 */
	static final Map<String, Severity> SEVERITY_KEYWORDS = buildSeverityKeywords();

	private static final ObjectMapper MAPPER = JsonMapper.builder()
		.enable(DeserializationFeature.USE_LONG_FOR_INTS)
		.build();

	/**
	 * Python 3.7+ {@code re.escape}: only these ASCII characters are backslash-escaped.
	 */
	private static final String PYTHON_RE_SPECIALS = "()[]{}?*+-|^$\\.&~# \t\n\r\f";

	private static Map<String, Severity> buildSeverityKeywords() {
		Map<String, Severity> keywords = new LinkedHashMap<>();
		keywords.put("key", Severity.CRITICAL);
		keywords.put("secret", Severity.CRITICAL);
		keywords.put("token", Severity.CRITICAL);
		keywords.put("password", Severity.CRITICAL);
		keywords.put("credential", Severity.CRITICAL);
		keywords.put("private-key", Severity.CRITICAL);
		keywords.put("api", Severity.HIGH);
		keywords.put("auth", Severity.HIGH);
		keywords.put("generic", Severity.MEDIUM);
		return keywords;
	}

	private final SecretsScannerTool tool;

	private final boolean scanGitHistory;

	public GitleaksSecretsScanner() {
		this(new SecretsGitleaksCli(), false);
	}

	public GitleaksSecretsScanner(boolean scanGitHistory) {
		this(new SecretsGitleaksCli(), scanGitHistory);
	}

	// Test seam: drive the same logic against a faked Gitleaks CLI.
	public GitleaksSecretsScanner(SecretsScannerTool tool) {
		this(tool, false);
	}

	public GitleaksSecretsScanner(SecretsScannerTool tool, boolean scanGitHistory) {
		this.tool = tool;
		this.scanGitHistory = scanGitHistory;
	}

	public boolean isScanGitHistory() {
		return this.scanGitHistory;
	}

	@Override
	public String getName() {
		return SCANNER_NAME;
	}

	@Override
	public boolean isAvailable() {
		return this.tool.isAvailable();
	}

	@Override
	public ValidationResult scan(Path skillPath) {
		ValidationResult result = new ValidationResult();

		if (!this.tool.isAvailable()) {
			result.addWarning("gitleaks not installed - secrets scanning skipped. " + this.tool.installHint());
			result.markScanIncomplete(SCANNER_NAME);
			return result;
		}

		Path scanRoot = resolve(skillPath);
		String source;
		Path cwd;
		if (this.scanGitHistory) {
			source = scanRoot.toString();
			cwd = null;
		}
		else {
			// Keep no-git finding paths relative to the requested scan root so
			// allowlists cannot match unrelated absolute ancestors. Direct files
			// run from their parent, with "./" protecting option-like filenames
			// while preserving Gitleaks' native ignore semantics.
			boolean scanIsDir = Files.isDirectory(scanRoot);
			source = scanIsDir ? "." : "./" + scanRoot.getFileName();
			cwd = scanIsDir ? scanRoot : scanRoot.getParent();
		}

		Path configPath = createTempConfig(buildConfig());
		try {
			List<String> args = new ArrayList<>(List.of("detect", "--source", source, "--report-format", "json",
					"--report-path", "-", "--exit-code", String.valueOf(GITLEAKS_FINDINGS_EXIT_CODE), "--config",
					configPath.toString()));
			if (!this.scanGitHistory) {
				args.add("--no-git");
			}

			SecretsScannerTool.RunResult toolResult = this.tool.run(args, cwd);

			if (toolResult.errorMessage() != null) {
				String hint = toolResult.errorMessage().startsWith("couldn't ") ? this.tool.installHint() : "";
				result.addWarning(rstripDotSpace(toolResult.errorMessage() + ". " + hint));
				result.markScanIncomplete(SCANNER_NAME);
				return result;
			}
			result.recordScanner(SCANNER_NAME, this.tool.version());

			// The custom findings code disambiguates findings from Gitleaks'
			// default exit 1, which is also used for operational failures.
			if (toolResult.exitCode() == 0) {
				if (toolResult.stdout().strip().isEmpty()) {
					result.addSuccess("gitleaks", "No secrets detected by Gitleaks");
				}
				else {
					JsonNode findings = parseJsonOutput(toolResult.stdout());
					if (isEmptyJsonArray(findings)) {
						result.addSuccess("gitleaks", "No secrets detected by Gitleaks");
					}
					else if (isNonEmptyObjectList(findings)) {
						processFindings(findings, result);
						result.addError(
								"Gitleaks returned findings with clean exit code 0; scanner status is inconsistent");
						result.markScanIncomplete(SCANNER_NAME);
					}
					else {
						result.addError("Gitleaks clean exit did not return a valid empty JSON report");
						result.markScanIncomplete(SCANNER_NAME);
					}
				}
			}
			else if (toolResult.exitCode() == GITLEAKS_FINDINGS_EXIT_CODE) {
				JsonNode findings = parseJsonOutput(toolResult.stdout());
				if (isNonEmptyObjectList(findings)) {
					processFindings(findings, result);
				}
				else {
					result.addError("Gitleaks findings exit did not return a valid nonempty JSON report");
					result.markScanIncomplete(SCANNER_NAME);
				}
			}
			else {
				String error = toolResult.stderr().strip().isEmpty() ? "scanner output redacted"
						: truncate(toolResult.stderr().strip(), 200);
				result.addError("Gitleaks error (exit code " + toolResult.exitCode() + "): " + error);
				result.markScanIncomplete(SCANNER_NAME);
			}
		}
		finally {
			deleteQuietly(configPath);
		}

		return result;
	}

	// Artifact snapshots carry harvested test credentials, so the config allowlist skips
	// them (Gitleaks has no exclude flag).
	static String buildConfig() {
		StringBuilder artifactPaths = new StringBuilder();
		int index = 0;
		for (String name : new TreeSet<>(Constants.SCAN_EXCLUDED_DIRS)) {
			if (index++ > 0) {
				artifactPaths.append('\n');
			}
			artifactPaths.append("    '''(^|/)").append(pythonReEscape(name)).append("(/|$)''',");
		}
		return ALLOWLIST_HEAD + artifactPaths + ALLOWLIST_TAIL + NVIDIA_RULES;
	}

	static Path createTempConfig(String content) {
		try {
			Path configPath = Files.createTempFile("skillevaluator_", ".toml");
			Files.writeString(configPath, content, StandardCharsets.UTF_8);
			return configPath;
		}
		catch (IOException ex) {
			throw new java.io.UncheckedIOException(ex);
		}
	}

	static String pythonReEscape(String text) {
		StringBuilder out = new StringBuilder(text.length() + 4);
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (PYTHON_RE_SPECIALS.indexOf(c) >= 0) {
				out.append('\\');
			}
			out.append(c);
		}
		return out.toString();
	}

	static void processFindings(JsonNode findings, ValidationResult result) {
		result.addMessage("Gitleaks found " + findings.size() + " potential secret(s)");

		for (JsonNode finding : findings) {
			Finding converted = convertFinding(finding);
			// Python: is_error=severity.is_error()
			result.addStructuredFinding(converted, converted.getSeverity().isError());
		}
	}

	static Finding convertFinding(JsonNode finding) {
		String ruleId = textOr(finding.get("RuleID"), "unknown");
		String description = textOr(finding.get("Description"), "Secret detected");
		String filePath = textOr(finding.get("File"), "unknown");
		int line = (finding.get("StartLine") != null && finding.get("StartLine").isNumber())
				? finding.get("StartLine").intValue() : 0;

		String message = description + " in " + filePath + ":" + line + " [" + ruleId + "]";
		// Deliberately no Secret/Match: the reported value must never reach a report.
		return new Finding("SECRET", determineSeverity(finding), ruleId, message, filePath, line, null,
				"Remove the secret from " + filePath + ", revoke it, and read it from an environment variable", null);
	}

	static Severity determineSeverity(JsonNode finding) {
		List<String> tags = new ArrayList<>();
		JsonNode tagsNode = finding.get("Tags");
		if (tagsNode != null && tagsNode.isArray()) {
			for (JsonNode tag : tagsNode) {
				tags.add(tag.isTextual() ? tag.textValue() : String.valueOf(tag));
			}
		}
		return determineSeverity((finding.get("RuleID") != null && finding.get("RuleID").isTextual())
				? finding.get("RuleID").textValue() : "unknown", tags);
	}

	static Severity determineSeverity(String ruleId, List<String> tags) {
		for (String tag : tags) {
			Severity severity = keywordSeverity(tag.toLowerCase(Locale.ROOT));
			if (severity != null) {
				return severity;
			}
		}
		Severity fromRule = keywordSeverity(ruleId.toLowerCase(Locale.ROOT));
		return (fromRule != null) ? fromRule : Severity.HIGH;
	}

	private static Severity keywordSeverity(String haystack) {
		for (Map.Entry<String, Severity> entry : SEVERITY_KEYWORDS.entrySet()) {
			if (haystack.contains(entry.getKey())) {
				return entry.getValue();
			}
		}
		return null;
	}

	static JsonNode parseJsonOutput(String output) {
		if (output == null || output.isBlank()) {
			return null;
		}
		try {
			return MAPPER.readTree(output);
		}
		catch (JacksonException ex) {
			return null;
		}
	}

	private static boolean isEmptyJsonArray(JsonNode node) {
		return node != null && node.isArray() && node.isEmpty();
	}

	private static boolean isNonEmptyObjectList(JsonNode node) {
		if (node == null || !node.isArray() || node.isEmpty()) {
			return false;
		}
		for (JsonNode item : node) {
			if (!item.isObject()) {
				return false;
			}
		}
		return true;
	}

	private static Path resolve(Path path) {
		Path absolute = path.toAbsolutePath().normalize();
		try {
			return absolute.toRealPath();
		}
		catch (IOException ex) {
			// Python resolve(strict=False) keeps a path that does not exist yet.
			return absolute;
		}
	}

	static String rstripDotSpace(String text) {
		int end = text.length();
		while (end > 0 && (text.charAt(end - 1) == '.' || text.charAt(end - 1) == ' ')) {
			end--;
		}
		return text.substring(0, end);
	}

	static String truncate(String text, int limit) {
		if (text == null) {
			return "";
		}
		if (text.codePointCount(0, text.length()) <= limit) {
			return text;
		}
		return text.substring(0, text.offsetByCodePoints(0, limit));
	}

	// The default applies only to a missing key; a present null still renders downstream.
	private static String textOr(JsonNode node, String fallback) {
		if (node == null || node.isMissingNode()) {
			return fallback;
		}
		if (node.isNull()) {
			return "None";
		}
		if (node.isTextual()) {
			return node.textValue();
		}
		if (node.isNumber()) {
			return String.valueOf(node.numberValue());
		}
		if (node.isBoolean()) {
			return node.booleanValue() ? "True" : "False";
		}
		return node.toString();
	}

	private static void deleteQuietly(Path path) {
		try {
			Files.deleteIfExists(path);
		}
		catch (IOException ignored) {
			// Python unlink(missing_ok=True): a leftover temp config is not a scan
			// failure.
		}
	}

}
