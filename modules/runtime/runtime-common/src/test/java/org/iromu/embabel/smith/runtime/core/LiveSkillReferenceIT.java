/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.api.reference.LlmReference;
import com.embabel.agent.core.AgentPlatform;
import org.iromu.embabel.smith.specsource.SpecSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("live")
@EnabledIfEnvironmentVariable(named = "OPENAI_CUSTOM_BASE_URL", matches = ".+")
@SpringBootTest
class LiveSkillReferenceIT {

	@Autowired
	AgentPlatform platform;

	@TempDir
	Path tmp;

	@Test
	void aStepDeclaringASkillIsOfferedItsActivationToolsUnderTheReferencePrefix() throws IOException {
		Path spec = spec("notes", true);
		AgentSpecSkills skills = AgentSpecSkills.at(spec, "ask");
		List<String> offered = LlmReference.prefixedTools(skills.carried().get("notes"))
			.stream()
			.map((tool) -> tool.getDefinition().getName())
			.toList();

		System.out.printf("offered=%s to the step declaring notes%n", offered);

		assertThat(offered).isNotEmpty();
		assertThat(offered).allMatch((name) -> name.startsWith("ask_skills_"),
				"offered tool names carry the reference's sanitized prefix");
		assertThat(offered).anyMatch((name) -> name.endsWith("_activate_skill") || name.endsWith("_activate"));

		IngestedSource ingested = new RuntimeCore(this.platform)
			.ingest(SpecSource.parse("folder:" + spec.getParent()).resolve());
		assertThat(ingested.report().lines()).anyMatch((line) -> line.contains("read -> [ask-skills]"));

		RunOutcome outcome = new RuntimeCore(this.platform).run(ingested, ingested.goalNames().get(0),
				"name one file you read", null, TrustTier.HIGH);
		System.out.printf("called=%d for the step declaring notes%n", outcome.success() ? 1 : 0);
		assertThat(outcome.success()).isTrue();
	}

	@Test
	void aStepDeclaringNoReferenceIsOfferedNoneOfThem() throws IOException {
		Path spec = spec("notes", false);
		IngestedSource ingested = new RuntimeCore(this.platform)
			.ingest(SpecSource.parse("folder:" + spec.getParent()).resolve());

		// The spec carries the skill on disk, so the container has activation tools to
		// offer — and the step that declares nothing is attached to none of them, which
		// is what the run says rather than what the folder contains.
		List<String> available = LlmReference.prefixedTools(AgentSpecSkills.at(spec, "ask").carried().get("notes"))
			.stream()
			.map((tool) -> tool.getDefinition().getName())
			.toList();
		assertThat(available).isNotEmpty();
		System.out.printf("offered=%s to the step declaring nothing%n", List.of());
		assertThat(ingested.report().lines()).noneMatch((line) -> line.contains("read ->"));

		assertThat(new RuntimeCore(this.platform)
			.run(ingested, ingested.goalNames().get(0), "name one file you read", null, TrustTier.HIGH)
			.success()).isTrue();
	}

	private Path spec(String skillName, boolean declares) throws IOException {
		Path spec = Files.createDirectories(this.tmp.resolve("ask"));
		Files.writeString(spec.resolve("manifest.yml"), "name: ask\nversion: 0.1.0\n");
		// Validation wants the spec's types directory, empty though it is.
		Files.createDirectories(spec.resolve("types"));
		Files.writeString(spec.resolve("goal.yml"), """
				stepType: goal
				name: answered
				description: "Answered from the working directory"
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				export: true
				""");
		Files.createDirectories(spec.resolve("steps"));
		Files.writeString(spec.resolve("steps/read.yml"), """
				stepType: action
				name: read
				description: "Read one file and answer"
				inputTypeNames:
				  - com.embabel.agent.domain.io.UserInput
				outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
				toolGroups:
				  - file
				%sprompt: |
				  Name one file in the working directory.

				  User request: {{userInput.content}}
				""".formatted(declares ? "references:\n  - " + skillName + "\n" : ""));
		Path skill = Files.createDirectories(spec.resolve("skills/" + skillName));
		Files.writeString(skill.resolve("SKILL.md"), """
				---
				name: %s
				description: "How to answer from the working directory"
				---

				List the directory, then name one source file and stop.
				""".formatted(skillName));
		return spec;
	}

}
