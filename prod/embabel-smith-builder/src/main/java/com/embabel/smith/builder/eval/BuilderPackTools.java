/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.builder.eval;

import java.util.ArrayList;
import java.util.List;

import com.embabel.agent.api.tool.Tool;
import com.embabel.smith.builder.tools.AgentSpecValidationTool;
import com.embabel.smith.builder.tools.ToolOutput;
import com.embabel.smith.builder.tools.ToolSurface;
import com.embabel.smith.common.validation.ValidationIssue;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The builder's validator as a callable tool, so a step of a builder pack can call
 * {@link AgentSpecValidationTool} and re-draft against the findings.
 *
 * <p>
 * Reaches a step through a group ({@code validate}), not through a deploy — the deploy's
 * own tool list is empty by design because {@code PromptedActionSpec.emit} selects from
 * it by name, which {@code ActionStepSpec} cannot express. The argument is a spec JSON
 * (not a directory path) because a drafting step has no pack on disk to point at; its
 * pending answer is what needs checking. Findings split in two: those the model must fix,
 * then those the build's normalizer patches itself.
 *
 * @author Ivan Rodriguez
 */
public final class BuilderPackTools {

	/** The tool name a model may call. */
	public static final String VALIDATE_PACK = "validatePack";

	/**
	 * The single argument's name in the schema: the spec JSON the step is about to
	 * return.
	 */
	public static final String SPEC_JSON = "specJson";

	/**
	 * The tool description the model reads, mirroring the adapter's own {@code @LlmTool}.
	 */
	private static final String DESCRIPTION = "Validate an agent spec and report its findings (exported goal, "
			+ "unresolved type references, prompt variables that no declared input binds). The argument is the "
			+ "spec JSON you are about to return, not a path to a pack on disk. Returns nothing when the spec "
			+ "is well-formed.";

	/** The parameter description the model reads for {@link #SPEC_JSON}. */
	private static final String SPEC_JSON_DESCRIPTION = "The agent spec this step is about to return, as its JSON "
			+ "document (manifest, goal, steps, types)";

	private static final ObjectMapper JSON = new ObjectMapper();

	private BuilderPackTools() {
	}

	/**
	 * The validator as a callable tool: {@link #VALIDATE_PACK} with one named string
	 * argument, whose body calls {@link AgentSpecValidationTool} and reports what the
	 * validator found, split by what the build can do about each finding. An identical
	 * repeat of the call is answered from the first one: the validator is a pure function
	 * of the spec text it is given, so a step that re-sends an unchanged draft is shown
	 * it already asked rather than paying for the same deterministic check twice.
	 * @param surface the surface the driver populated for this build, of which this tool
	 * uses the memo
	 * @return the tool the {@code validate} group carries
	 */
	public static Tool validationTool(ToolSurface surface) {
		return Tool.Companion.of(VALIDATE_PACK, DESCRIPTION,
				Tool.InputSchema.of(Tool.Parameter.string(SPEC_JSON, SPEC_JSON_DESCRIPTION, true)),
				Tool.Metadata.DEFAULT, (Tool.Function) (arguments) -> Tool.Result
					.text(ToolOutput.cap(surface.remembered(VALIDATE_PACK, arguments, () -> findings(arguments)))));
	}

	// The tool's body: the validator's findings for the spec the model sent, split by
	// what the build can do about each.
	static String findings(String arguments) {
		String spec = specJson(arguments);
		if (spec.isBlank()) {
			return "validatePack needs the '" + SPEC_JSON + "' argument: the agent spec JSON this step is about "
					+ "to return.";
		}
		AgentSpecValidationTool.ValidationReport report = new AgentSpecValidationTool().validatePack(spec);
		if (report.issues().isEmpty() && report.patchedByBuild().isEmpty()) {
			return "No findings: the agent spec is well-formed.";
		}
		List<String> lines = new ArrayList<>();
		if (report.issues().isEmpty()) {
			lines.add("No findings you need to fix.");
		}
		else {
			report.issues().forEach((issue) -> lines.add(describe(issue)));
		}
		if (!report.patchedByBuild().isEmpty()) {
			lines.add("The build's normalizer fixes these itself, so no edit is needed for them:");
			report.patchedByBuild().forEach((issue) -> lines.add("  " + describe(issue)));
		}
		return String.join("\n", lines);
	}

	// The spec the model meant. A schema-conforming call is {"specJson": "..."}; a call
	// that named nothing but carries a spec anyway is read from the raw text, because a
	// model with the spec in front of it usually sends it rather than naming it.
	static String specJson(String arguments) {
		String raw = (arguments != null) ? arguments.trim() : "";
		if (raw.startsWith("{")) {
			try {
				JsonNode named = JSON.readTree(raw).get(SPEC_JSON);
				if (named != null && named.isTextual()) {
					return named.asText().trim();
				}
				return looksLikeSpec(raw) ? raw : "";
			}
			catch (Exception ignored) {
				// Brace-led but not JSON: there is no spec to read here, so the call
				// carried no argument rather than one written with a brace.
				return "";
			}
		}
		return raw.replaceAll("^\"|\"$", "");
	}

	// Whether a JSON object with no SPEC_JSON key on it is nonetheless a spec.
	private static boolean looksLikeSpec(String raw) {
		return raw.contains("\"steps\"") || raw.contains("\"goal\"");
	}

	private static String describe(ValidationIssue issue) {
		return issue.code() + " — " + issue.message()
				+ ((issue.location() == null) ? "" : " [" + issue.location() + "]");
	}

}
