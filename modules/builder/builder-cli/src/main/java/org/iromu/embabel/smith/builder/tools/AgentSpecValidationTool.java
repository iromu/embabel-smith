/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.tools;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.embabel.agent.api.annotation.LlmTool;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.iromu.embabel.smith.builder.core.AgentSpecNormalizer;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.validation.AgentSpecValidator;
import org.iromu.embabel.smith.specformat.validation.ValidationIssue;
import org.iromu.embabel.smith.specformat.validation.ValidationResult;

// The findings come from the normalized spec the build would ship: validating the model's
// raw text would hand it homework the build patches by itself.
public class AgentSpecValidationTool {

	private static final ObjectMapper JSON = new ObjectMapper()
		.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

	private final AgentSpecValidator validator = new AgentSpecValidator();

	@LlmTool(description = "Validate an agent spec and report its findings (exported goal, "
			+ "unresolved type references, prompt variables that no declared input binds). The argument is the "
			+ "spec JSON you are about to return, not a path to a pack on disk. Returns nothing when the spec "
			+ "is well-formed.")
	public ValidationReport validatePack(String specJson) {
		AgentSpec draft;
		try {
			draft = JSON.readValue(AgentSpecNormalizer.extractJson(specJson), AgentSpec.class);
		}
		catch (IOException | RuntimeException ex) {
			// The finding the directory-taking entry point reports for the same
			// situation, worded the same way, so a malformed answer reads alike whichever
			// way it arrived. Nothing of it reaches a normalizer, so nothing is patched.
			return new ValidationReport(
					List.of(ValidationIssue.of("PARSE_ERROR", "Failed to parse agent spec: " + ex.getMessage())),
					List.of());
		}
		ValidationResult asDrafted = this.validator.validate(draft);
		ValidationResult asBuilt = this.validator.validate(AgentSpecNormalizer.normalize(draft));
		return new ValidationReport(asBuilt.issues(), patchedByBuild(asDrafted, asBuilt));
	}

	/**
	 * The findings the build removes: raised against the draft, gone against the spec its
	 * normalizer produces. Matched on code, message and file rather than on code alone,
	 * so a step carrying both a variable the normalizer respells and one it cannot
	 * recognise does not have the second excused by the first.
	 * @param asDrafted the validator's findings against the text the model wrote
	 * @param asBuilt the validator's findings against the normalized spec the build would
	 * ship
	 * @return the findings present only in the draft
	 */
	private static List<ValidationIssue> patchedByBuild(ValidationResult asDrafted, ValidationResult asBuilt) {
		Set<String> stillThere = asBuilt.issues()
			.stream()
			.map(AgentSpecValidationTool::key)
			.collect(Collectors.toSet());
		return asDrafted.issues().stream().filter((issue) -> !stillThere.contains(key(issue))).toList();
	}

	private static String key(ValidationIssue issue) {
		return issue.code() + " " + issue.message() + " " + issue.location();
	}

	/**
	 * What a draft looks like to the build that would consume it.
	 *
	 * @param issues the findings that survive the build's own normalization — the draft
	 * as it would ship, which is the set {@code BuilderAgent.validateDraft} would reject
	 * it for
	 * @param patchedByBuild the findings the draft carries but
	 * {@code AgentSpecNormalizer} removes before the build validates it, so the tool can
	 * name them as the build's work rather than the model's
	 */
	public record ValidationReport(List<ValidationIssue> issues, List<ValidationIssue> patchedByBuild) {

		public boolean isValid() {
			return this.issues.isEmpty();
		}
	}

}
