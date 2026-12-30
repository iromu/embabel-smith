/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.embabel.agent.spec.model.PromptedActionSpec;
import com.embabel.agent.spec.model.StepSpec;
import com.embabel.agent.spec.yml.YmlStepSpecRepository;
import org.iromu.embabel.smith.runtime.TestSpecs;
import org.iromu.embabel.smith.specformat.io.Yaml;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StepSpecAssemblerTest {

	private final StepSpecAssembler assembler = new StepSpecAssembler();

	@Test
	void assemblesASingleSpecWithRenamedGoalAndSteps(@TempDir Path tmp) throws IOException {
		Path target = assembler.assemble(List.of(TestSpecs.root().resolve("extract")), tmp.resolve("steps"));

		assertThat(Files.isRegularFile(target.resolve("goal-0.yml"))).isTrue();
		assertThat(Files.isRegularFile(target.resolve("0-extractTopic.yml"))).isTrue();
		// manifest and types are not step specs
		assertThat(Files.isRegularFile(target.resolve("manifest.yml"))).isFalse();
		assertThat(Files.isDirectory(target.resolve("types"))).isFalse();
	}

	@Test
	void aPlainGoalStagesByteIdentically(@TempDir Path tmp) throws IOException {
		Path spec = TestSpecs.root().resolve("extract");

		Path target = assembler.assemble(List.of(spec), tmp.resolve("steps"));

		assertThat(Files.readAllBytes(target.resolve("goal-0.yml")))
			.isEqualTo(Files.readAllBytes(spec.resolve("goal.yml")));
	}

	@Test
	void aGoalCarryingExportKeysStagesUnderTheSmithStepType(@TempDir Path tmp) throws IOException {
		Path spec = Files.createDirectories(tmp.resolve("declared"));
		Files.writeString(spec.resolve("goal.yml"), """
				stepType: goal
				name: performResearch
				description: "The research is done"
				outputTypeName: TopicBrief
				export: true
				remote: true
				exportName: researchTool
				startingInputTypeNames:
				  - UserInput
				""");

		Path target = assembler.assemble(List.of(spec), tmp.resolve("staged"));

		Map<String, Object> staged = stagedStep(target, "goal-0.yml");
		assertThat(staged).containsEntry("stepType", SmithGoalSpec.class.getName())
			.containsEntry("name", "performResearch")
			.containsEntry("export", true)
			.containsEntry("remote", true)
			.containsEntry("exportName", "researchTool");
	}

	@Test
	void sameNamedStepFilesFromDifferentSpecsDoNotClobberEachOther(@TempDir Path tmp) throws IOException {
		Path target = assembler.assemble(List.of(TestSpecs.root().resolve("dup-a"), TestSpecs.root().resolve("dup-b")),
				tmp.resolve("steps"));

		assertThat(Files.isRegularFile(target.resolve("goal-0.yml"))).isTrue();
		assertThat(Files.isRegularFile(target.resolve("goal-1.yml"))).isTrue();
		assertThat(Files.isRegularFile(target.resolve("0-aStep.yml"))).isTrue();
		assertThat(Files.isRegularFile(target.resolve("1-bStep.yml"))).isTrue();
	}

	@Test
	void aSpecWithoutGoalYamlFails(@TempDir Path tmp) {
		assertThatThrownBy(
				() -> assembler.assemble(List.of(TestSpecs.root().resolve("dup-a/steps")), tmp.resolve("steps")))
			.isInstanceOf(IOException.class)
			.hasMessageContaining("no goal.yml");
	}

	@Test
	void aPinnedModelReachesTheStepSpecEmabelLoads(@TempDir Path tmp) throws IOException {
		Path target = assembler.assemble(List.of(TestSpecs.root().resolve("extract")), tmp.resolve("steps"),
				"claude-sonnet-4-6");

		assertThat(loadActionStep(target).getLlm().getModel()).isEqualTo("claude-sonnet-4-6");
	}

	@Test
	void aPinnedRoleReachesTheStepSpecEmabelLoads(@TempDir Path tmp) throws IOException {
		Path target = assembler.assemble(List.of(TestSpecs.root().resolve("extract")), tmp.resolve("steps"), null,
				"reasoning");

		assertThat(loadActionStep(target).getLlm().getRole()).isEqualTo("reasoning");
	}

	@Test
	void pinningModelAndRoleTogetherCarriesBothOntoTheStep(@TempDir Path tmp) throws IOException {
		Path target = assembler.assemble(List.of(TestSpecs.root().resolve("extract")), tmp.resolve("steps"), "gpt-4.1",
				"reasoning");

		PromptedActionSpec step = loadActionStep(target);
		assertThat(step.getLlm().getModel()).isEqualTo("gpt-4.1");
		assertThat(step.getLlm().getRole()).isEqualTo("reasoning");
	}

	@Test
	void noPinnedModelLeavesEveryStepAsTheSpecWroteIt(@TempDir Path tmp) throws IOException {
		Path target = assembler.assemble(List.of(TestSpecs.root().resolve("extract")), tmp.resolve("steps"), "");

		assertThat(stagedStep(target, "0-extractTopic.yml")).doesNotContainKey("llm");
	}

	@Test
	void aStepDeclaringSubagentsStagesWithTheNamesInItsToolsList(@TempDir Path tmp) throws IOException {
		Path spec = Files.createDirectories(tmp.resolve("compose"));
		Files.writeString(spec.resolve("goal.yml"), """
				stepType: goal
				name: composeDone
				description: "The composing goal is done"
				outputTypeName: BackgroundMessage
				export: true
				""");
		Files.createDirectories(spec.resolve("steps"));
		Files.writeString(spec.resolve("steps/composeWork.yml"), """
				stepType: action
				name: composeWork
				description: "Delegates to the target agent"
				inputTypeNames:
				  - com.embabel.agent.domain.io.UserInput
				outputTypeName: BackgroundMessage
				tools:
				  - some-tool
				subagents:
				  - name: target
				prompt: |
				  Delegate. {{userInput.content}}
				""");

		Path target = assembler.assemble(List.of(spec), tmp.resolve("staged"));

		Map<String, Object> staged = stagedStep(target, "0-composeWork.yml");
		// The names ride the tools list: upstream emits only the tools a step names.
		assertThat(((List<?>) staged.get("tools")).stream().map(String::valueOf).toList()).containsExactly("some-tool",
				"target");
		// The declaration itself stays for the reader of the staged copy.
		assertThat(staged).containsKey("subagents");
	}

	@Test
	void aStepDeclaringNoSubagentsStagesWithoutAToolsListItDidNotWrite(@TempDir Path tmp) throws IOException {
		Path target = assembler.assemble(List.of(TestSpecs.root().resolve("extract")), tmp.resolve("staged"));

		assertThat(stagedStep(target, "0-extractTopic.yml")).doesNotContainKey("tools");
	}

	@Test
	void pinningAModelKeepsTheOtherSettingsOfAStepThatAlreadyNamesOne(@TempDir Path tmp) throws IOException {
		Path spec = TestSpecs.library(tmp.resolve("lib"), "extract").resolve("extract");
		Map<String, Object> step = stagedStep(spec, "steps/extractTopic.yml");
		step.put("llm", Map.of("temperature", 0.9));
		Yaml.mapper().writeValue(spec.resolve("steps/extractTopic.yml").toFile(), step);

		Path target = assembler.assemble(List.of(spec), tmp.resolve("steps"), "gpt-4.1");

		Map<String, Object> llm = stagedStep(target, "0-extractTopic.yml");
		assertThat(asMap(llm.get("llm"))).containsEntry("model", "gpt-4.1").containsEntry("temperature", 0.9);
	}

	private PromptedActionSpec loadActionStep(Path stepsDir) {
		for (StepSpec<?> step : new YmlStepSpecRepository(stepsDir.toString(), List.of()).findAll()) {
			if (step instanceof PromptedActionSpec action) {
				return action;
			}
		}
		throw new IllegalStateException("no prompted action step loaded from " + stepsDir);
	}

	private Map<String, Object> stagedStep(Path dir, String file) throws IOException {
		return asMap(Yaml.mapper().readValue(dir.resolve(file).toFile(), Object.class));
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> asMap(Object value) {
		return (Map<String, Object>) value;
	}

}
