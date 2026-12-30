/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.GuardrailSpec;

public final class AgentSpecNormalizer {

	/**
	 * Matches a Jinja2 template reference such as {@code {{userInput}}} or
	 * {@code {{userInput.content}}}.
	 */
	private static final Pattern PROMPT_REF = Pattern
		.compile("\\{\\{\\s*([a-zA-Z0-9_]+)(?:\\.([a-zA-Z0-9_]+))?\\s*\\}\\}");

	private AgentSpecNormalizer() {
	}

	public static String extractJson(String raw) {
		String s = (raw != null) ? raw.trim() : "";
		int fence = s.indexOf("```");
		if (fence >= 0) {
			String after = s.substring(fence + 3);
			int nl = after.indexOf('\n');
			if (nl >= 0) {
				after = after.substring(nl + 1);
			}
			int close = after.lastIndexOf("```");
			if (close >= 0) {
				after = after.substring(0, close);
			}
			s = after.trim();
		}
		int start = s.indexOf('{');
		int end = s.lastIndexOf('}');
		if (start < 0 || end < 0 || end < start) {
			throw new IllegalStateException("No JSON object found in the model answer");
		}
		return s.substring(start, end + 1);
	}

	public static AgentSpec normalize(AgentSpec spec) {
		AgentSpecManifest manifest = spec.manifest();
		if (manifest == null || manifest.name() == null || manifest.name().isBlank()) {
			String name = (spec.goal() != null && spec.goal().name() != null) ? slug(spec.goal().name())
					: "generated-process";
			// The rebuilt manifest keeps the declarations the model wrote — the sample
			// input and the guardrails — which a replacement manifest would otherwise
			// silently drop.
			String sampleInput = (manifest != null) ? manifest.sampleInput() : null;
			List<GuardrailSpec> guardrails = (manifest != null) ? manifest.guardrails() : null;
			manifest = new AgentSpecManifest(name, "1.0.0", null, null, sampleInput, guardrails);
		}
		GoalStepSpec goal = spec.goal();
		if (goal != null && !goal.isExported()) {
			// Forcing export must not drop the goal's export declarations with it.
			goal = new GoalStepSpec(GoalStepSpec.STEP_TYPE, goal.name(), goal.description(), goal.outputTypeName(),
					true, goal.remote(), goal.exportName(), goal.startingInputTypeNames());
		}
		List<ActionStepSpec> steps = spec.steps().stream().map(AgentSpecNormalizer::canonicalizePromptVars).toList();
		return new AgentSpec(manifest, goal, spec.presentation(), steps, spec.formSteps(), spec.types(),
				spec.guardrails());
	}

	private static ActionStepSpec canonicalizePromptVars(ActionStepSpec step) {
		if (step.prompt() == null || step.prompt().isBlank() || step.inputTypeNames().isEmpty()) {
			return step;
		}
		Map<String, String> canonical = new LinkedHashMap<>();
		for (String input : step.inputTypeNames()) {
			String shortName = shortName(input);
			canonical.put(strip(shortName), decapitalize(shortName));
		}
		Matcher matcher = PROMPT_REF.matcher(step.prompt());
		StringBuilder sb = new StringBuilder();
		while (matcher.find()) {
			String var = matcher.group(1);
			String prop = matcher.group(2);
			String c = canonical.get(strip(var));
			String replacement = "{{" + ((c != null) ? c : var) + ((prop != null) ? "." + prop : "") + "}}";
			matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
		}
		matcher.appendTail(sb);
		String prompt = sb.toString();
		if (prompt.equals(step.prompt())) {
			return step;
		}
		return new ActionStepSpec(step.stepType(), step.name(), step.description(), step.inputTypeNames(),
				step.outputTypeName(), prompt, step.pre(), step.post(), step.cost(), step.value(), step.canRerun(),
				step.nullable(), step.toolGroups(), step.references(), step.llm(), step.tools(), step.subagents(),
				step.guardrails());
	}

	/**
	 * A file- and directory-safe form of a name.
	 * @param name the name to slug
	 * @return the lower-cased, hyphen-separated name
	 */
	static String slug(String name) {
		String s = name.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
		return s.isEmpty() ? "generated-process" : s;
	}

	private static String shortName(String typeName) {
		int idx = typeName.lastIndexOf('.');
		return (idx >= 0) ? typeName.substring(idx + 1) : typeName;
	}

	private static String decapitalize(String name) {
		if (name == null || name.isEmpty()) {
			return name;
		}
		return Character.toLowerCase(name.charAt(0)) + name.substring(1);
	}

	private static String strip(String name) {
		return name.toLowerCase().replaceAll("[^a-z0-9]", "");
	}

}
