/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.evaluator.validator;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import org.iromu.embabel.smith.skill.evaluator.model.Finding;
import org.iromu.embabel.smith.skill.evaluator.model.Severity;
import org.iromu.embabel.smith.skill.evaluator.model.ValidationResult;
import org.iromu.embabel.smith.skill.evaluator.util.Frontmatter;

public class VersionValidator extends ValidatorBase {

	/** Environment variable consulted when no explicit previous version is supplied. */
	public static final String PREVIOUS_VERSION_ENV = "SKILLEVALUATOR_PREVIOUS_VERSION";

	// Compiled ASCII-only like Python's re.ASCII: non-ASCII digits such as U+FF11 must
	// fail.
	private static final String SEMVER_COMPONENT = "(?:0|[1-9][0-9]{0,8})";

	private static final Pattern SEMVER_RE = Pattern
		.compile("^" + SEMVER_COMPONENT + "\\." + SEMVER_COMPONENT + "\\." + SEMVER_COMPONENT + "$");

	private final String previousVersion;

	public VersionValidator(String previousVersion) {
		this.previousVersion = (previousVersion != null) ? previousVersion : System.getenv(PREVIOUS_VERSION_ENV);
	}

	public VersionValidator() {
		this(null);
	}

	public String getPreviousVersion() {
		return this.previousVersion;
	}

	@Override
	public String getName() {
		return "Semantic Version Validation";
	}

	@Override
	public String getDescription() {
		return "Validate optional metadata.version labels and require strict bumps";
	}

	@Override
	public ValidationResult validate(Path skillPath) {
		return validateFolderOrSkill(skillPath, this::validateSingleSkill, "Validating semantic versions for", false,
				false);
	}

	// Only metadata.version: a legacy top-level "1.0" would now fail strict semver on old
	// skills.
	private static String extractVersion(Map<String, Object> frontmatter) {
		Object metadata = frontmatter.get("metadata");
		if (metadata instanceof Map<?, ?> map && map.containsKey("version")) {
			Object rawValue = map.get("version");
			if (rawValue == null) {
				return "";
			}
			String value = pythonStr(rawValue).strip();
			if (!value.isEmpty()) {
				return value;
			}
		}
		return "";
	}

	private static String pythonStr(Object value) {
		if (value instanceof Boolean bool) {
			return bool ? "True" : "False";
		}
		if (value instanceof Double || value instanceof Float) {
			double d = ((Number) value).doubleValue();
			if (d == Math.rint(d) && !Double.isInfinite(d)) {
				// Python repr of a whole float keeps ".0"; the semver check rejects it
				// either way.
				return Double.toString(d);
			}
			return Double.toString(d);
		}
		return String.valueOf(value);
	}

	private static int[] versionTuple(String version) {
		String[] parts = version.split("\\.", -1);
		if (parts.length != 3) {
			return null;
		}
		try {
			return new int[] { Integer.parseInt(parts[0].strip()), Integer.parseInt(parts[1].strip()),
					Integer.parseInt(parts[2].strip()) };
		}
		catch (NumberFormatException ex) {
			return null;
		}
	}

	private static boolean matchesSemver(String value) {
		return SEMVER_RE.matcher(value).matches();
	}

	private boolean validatePreviousVersion(String current, Path manifest, ValidationResult result) {
		if (this.previousVersion == null || this.previousVersion.isEmpty()) {
			return true;
		}

		String previous = this.previousVersion.strip();
		if (!matchesSemver(previous)) {
			result.addFinding(new Finding("VERSION", Severity.HIGH, "previous_version_semver",
					"Previous version '" + previous + "' is not strict semantic version x.y.z", manifest.toString(),
					null, null, "Pass --previous-version as major.minor.patch", null));
			return false;
		}

		if (current.isEmpty()) {
			result.addFinding(new Finding("VERSION", Severity.HIGH, "version_missing",
					"metadata.version is missing even though a previous version " + "('" + previous + "') was supplied",
					manifest.toString(), null, null, "Keep metadata.version and bump major, minor, or patch", null));
			return false;
		}

		int[] currentTuple = versionTuple(current);
		int[] previousTuple = versionTuple(previous);
		if (currentTuple == null || previousTuple == null) {
			String checkName = (currentTuple != null) ? "previous_version_semver" : "version_semver";
			String invalidValue = (currentTuple != null) ? previous : current;
			result.addFinding(new Finding("VERSION", Severity.HIGH, checkName,
					"Version '" + invalidValue + "' could not be parsed as strict semantic version x.y.z",
					manifest.toString(), null, null,
					"Use bounded ASCII major.minor.patch components without leading zeroes", null));
			return false;
		}

		if (compareTuples(currentTuple, previousTuple) <= 0) {
			result.addFinding(new Finding("VERSION", Severity.HIGH, "version_monotonic",
					"Version '" + current + "' must be greater than previous '" + previous + "'", manifest.toString(),
					null, null, "Bump major, minor, or patch before submitting the change; "
							+ "reusing the previous version label is not allowed",
					null));
			return false;
		}

		return true;
	}

	private static int compareTuples(int[] left, int[] right) {
		for (int i = 0; i < left.length; i++) {
			int cmp = Integer.compare(left[i], right[i]);
			if (cmp != 0) {
				return cmp;
			}
		}
		return 0;
	}

	private ValidationResult validateSingleSkill(Path skillPath) {
		ValidationResult result = new ValidationResult();
		result.setValidatorName(getName());
		result.setValidatorDescription(getDescription());

		Path manifest = findSkillManifest(skillPath);
		if (manifest == null) {
			result.addError("No SKILL.md found in " + skillPath);
			return result;
		}

		Frontmatter.FrontmatterOutcome outcome = Frontmatter.parse(manifest);
		result.merge(outcome.result());
		if (outcome.parsed() == null || outcome.parsed().yamlData() == null) {
			return result;
		}

		String current = extractVersion(outcome.parsed().yamlData());
		if (current.isEmpty()) {
			if (!validatePreviousVersion(current, manifest, result)) {
				return result;
			}
			Map<String, Object> metadata = new LinkedHashMap<>();
			metadata.put("previous_version", this.previousVersion);
			result.addSuccess("version_optional",
					"No semantic version label present; resource will use commit-hash history", metadata);
			return result;
		}

		if (!matchesSemver(current)) {
			result.addFinding(new Finding("VERSION", Severity.HIGH, "version_semver",
					"Version '" + current + "' is not strict semantic version x.y.z", manifest.toString(), null, null,
					"Use a quoted string in major.minor.patch form, e.g. "
							+ "version: \"1.2.3\" (unquoted YAML values like 1.0 are "
							+ "parsed as numbers and stringified without a patch component)",
					null));
			return result;
		}

		if (!validatePreviousVersion(current, manifest, result)) {
			return result;
		}

		Map<String, Object> metadata = new LinkedHashMap<>();
		metadata.put("version", current);
		metadata.put("previous_version", this.previousVersion);
		result.addSuccess("version_semver", "Valid semantic version: " + current, metadata);
		return result;
	}

}
