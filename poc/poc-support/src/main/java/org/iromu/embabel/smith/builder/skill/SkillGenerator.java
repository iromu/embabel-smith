/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.skill;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.iromu.embabel.smith.builder.core.PromptData;
import org.iromu.embabel.smith.builder.core.SpecPromptCaller;

// The skill name is fixed by the description, so rebuilding the same description targets
// the same skill folder.
public class SkillGenerator {

	/**
	 * How many inspection findings one redraft request carries. The bound is here, on the
	 * class that applies it, because it protects the prompt and nothing else: a
	 * pathological draft can report findings without limit, and the build report is not
	 * capped by it.
	 */
	static final int MAX_FINDINGS_IN_PROMPT = 20;

	private final SpecPromptCaller caller;

	private final String prompt;

	private final ObjectMapper json = new ObjectMapper();

	public SkillGenerator(SpecPromptCaller caller, String prompt) {
		this.caller = caller;
		this.prompt = prompt;
	}

	/**
	 * Generates a skill for the named responsibility.
	 * @param skillName the skill name to use (derived from the description).
	 * @param description the business-process description.
	 * @return the generated skill.
	 * @throws IllegalStateException when the model omits the description or the body.
	 */
	public Skill generate(String skillName, String description) {
		return generate(skillName, description, List.of());
	}

	// The findings are appended to the unchanged instruction block, so a redraft fixes
	// the
	// named findings rather than answering a different question.
	public Skill generate(String skillName, String description, List<String> blockingFindings) {
		String user = "Below is a business-process description. Generate the skill for the skill named '" + skillName
				+ "'.\n\n" + PromptData.block("document", description) + redraftFindings(blockingFindings);
		JsonNode node = LlmJson.callAndParse(this.caller, this.prompt, user, 3, "the generated skill",
				(raw) -> this.json.readTree(raw));
		String skillDescription = node.path("description").asText("");
		String body = node.path("body").asText("");
		if (skillDescription.isBlank() || body.isBlank()) {
			throw new IllegalStateException("Skill generation returned a missing description or body");
		}
		return new Skill(skillName, skillDescription, body, scripts(node.path("scripts")));
	}

	// A blank script is dropped, but a name that is not a .js file stops the build —
	// dropping it quietly would leave the body pointing at a file never written.
	private static List<SkillScript> scripts(JsonNode scripts) {
		if (!scripts.isArray() || scripts.isEmpty()) {
			return List.of();
		}
		Map<String, SkillScript> byPath = new LinkedHashMap<>();
		for (JsonNode script : scripts) {
			String content = script.path("content").asText("");
			if (content.isBlank()) {
				continue;
			}
			String declaredPath = script.path("path").asText(script.path("name").asText(""));
			try {
				SkillScript parsed = SkillScript.of(declaredPath, content.strip() + "\n");
				byPath.put(parsed.path(), parsed);
			}
			catch (IllegalArgumentException ex) {
				throw new IllegalStateException(
						"Skill generation returned a script that is not a JavaScript file: " + ex.getMessage(), ex);
			}
		}
		return List.copyOf(byPath.values());
	}

	/**
	 * The redraft instruction and the findings it names, or nothing for a first draft.
	 * Findings beyond {@link #MAX_FINDINGS_IN_PROMPT} are counted rather than quoted, so
	 * the model is not told the list was the whole verdict.
	 * @param blockingFindings the previous round's blocking findings
	 * @return the text to append to the generation request, empty for a first draft
	 */
	private static String redraftFindings(List<String> blockingFindings) {
		if (blockingFindings.isEmpty()) {
			return "";
		}
		List<String> quoted = blockingFindings.stream().limit(MAX_FINDINGS_IN_PROMPT).toList();
		String findings = String.join("\n", quoted);
		int omitted = blockingFindings.size() - quoted.size();
		if (omitted > 0) {
			findings = findings + "\n(and " + omitted + " more findings of the same kind)";
		}
		return "\n\nA previous draft of this skill was refused by the skill inspection gate. Rewrite it so every "
				+ "finding below is resolved, keeping what the earlier draft already got right.\n\n"
				+ PromptData.block("findings", findings);
	}

}
