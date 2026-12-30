/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.io;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.FormStepSpec;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.GuardrailSpec;
import org.iromu.embabel.smith.specformat.model.LlmSpec;
import org.iromu.embabel.smith.specformat.model.ReferenceSpec;
import org.iromu.embabel.smith.specformat.model.SubagentSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies task 1.2: a agent spec written to disk can be read back losslessly.
 */
class AgentSpecRoundTripTest {

	@Test
	void writesThenReadsBackLosslessly(@TempDir Path dir) throws Exception {
		AgentSpec spec = SampleAgentSpecs.explainer();

		Path written = new AgentSpecWriter().write(spec, dir);
		AgentSpec readBack = new AgentSpecReader().read(written);

		assertThat(readBack).isEqualTo(spec);
		assertThat(readBack.name()).isEqualTo("explainer");
		assertThat(readBack.goalOutputType()).isEqualTo(SampleAgentSpecs.BACKGROUND_MESSAGE);
		assertThat(readBack.steps()).hasSize(2);
		assertThat(readBack.types()).hasSize(1);
	}

	@Test
	void producesTheExpectedDirectoryLayout(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(SampleAgentSpecs.explainer(), dir);

		assertThat(Files.isRegularFile(dir.resolve("manifest.yml"))).isTrue();
		assertThat(Files.isRegularFile(dir.resolve("goal.yml"))).isTrue();
		assertThat(Files.isRegularFile(dir.resolve("steps/extractTopic.yml"))).isTrue();
		assertThat(Files.isRegularFile(dir.resolve("steps/writeExplainer.yml"))).isTrue();
		assertThat(Files.isRegularFile(dir.resolve("types/TopicBrief.yml"))).isTrue();
	}

	@Test
	void roundTripsASpecWithNoIntermediateTypes(@TempDir Path dir) throws Exception {
		AgentSpec spec = SampleAgentSpecs.singleStep();

		new AgentSpecWriter().write(spec, dir);
		AgentSpec readBack = new AgentSpecReader().read(dir);

		assertThat(readBack).isEqualTo(spec);
		assertThat(readBack.types()).isEmpty();
		// the empty types/ dir is still present (with a .gitkeep placeholder)
		assertThat(Files.isDirectory(dir.resolve("types"))).isTrue();
	}

	@Test
	void rewritesIdempotentlyClearingStaleFiles(@TempDir Path dir) throws Exception {
		AgentSpecWriter writer = new AgentSpecWriter();

		// First write a spec that has two steps and an intermediate type.
		writer.write(SampleAgentSpecs.explainer(), dir);
		assertThat(Files.isRegularFile(dir.resolve("types/TopicBrief.yml"))).isTrue();
		assertThat(Files.isRegularFile(dir.resolve("steps/extractTopic.yml"))).isTrue();

		// Re-write the SAME directory with a spec that has one step and no types.
		writer.write(SampleAgentSpecs.singleStep(), dir);

		AgentSpec readBack = new AgentSpecReader().read(dir);
		assertThat(readBack).isEqualTo(SampleAgentSpecs.singleStep());
		assertThat(readBack.types()).isEmpty();
		// Stale files from the first write are gone; the empty types/ now has a .gitkeep.
		assertThat(Files.isRegularFile(dir.resolve("types/TopicBrief.yml"))).isFalse();
		assertThat(Files.isRegularFile(dir.resolve("steps/extractTopic.yml"))).isFalse();
		assertThat(Files.isRegularFile(dir.resolve("steps/say.yml"))).isTrue();
		assertThat(Files.isRegularFile(dir.resolve("types/.gitkeep"))).isTrue();
	}

	@Test
	void refusesAStepNameThatWouldEscapeTheStepsDirectory(@TempDir Path dir) {
		GoalStepSpec goal = new GoalStepSpec("goal", "notesTaken", "Notes have been taken",
				SampleAgentSpecs.BACKGROUND_MESSAGE, true);
		ActionStepSpec escaping = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "../evil", "Escape",
				List.of(SampleAgentSpecs.USER_INPUT), SampleAgentSpecs.BACKGROUND_MESSAGE,
				"Take notes on: {{userInput.content}}", null, null, null, null, null, null, null, null);
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("notes", "1.0.0"), goal, List.of(escaping), List.of());

		assertThatThrownBy(() -> new AgentSpecWriter().write(spec, dir)).isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("../evil");

		assertThat(Files.exists(dir.resolve("evil.yml"))).isFalse();
	}

	@Test
	void roundTripsAStepThatDeclaresReferences(@TempDir Path dir) throws Exception {
		AgentSpec spec = specDeclaringReferences("repo-notes", "shell-helpers");

		new AgentSpecWriter().write(spec, dir);
		AgentSpec readBack = new AgentSpecReader().read(dir);

		assertThat(readBack).isEqualTo(spec);
		assertThat(readBack.step("noteItDown").references()).containsExactly(ReferenceSpec.of("repo-notes"),
				ReferenceSpec.of("shell-helpers"));

		// Rewrite from what was READ, and check the step file rather than only the model:
		// the reader drops an unknown key silently, so a rewrite that stops serializing
		// the component loses the capability without failing anything until the second
		// write.
		Path rewritten = dir.resolve("rewritten");
		new AgentSpecWriter().write(readBack, rewritten);

		String stepFile = Files.readString(rewritten.resolve("steps/noteItDown.yml"));
		assertThat(stepFile).contains("references:").contains("repo-notes").contains("shell-helpers");
		assertThat(new AgentSpecReader().read(rewritten).step("noteItDown").references())
			.containsExactly(ReferenceSpec.of("repo-notes"), ReferenceSpec.of("shell-helpers"));
	}

	@Test
	void roundTripsAStepThatDeclaresAReferenceInline(@TempDir Path dir) throws Exception {
		ReferenceSpec declaration = new ReferenceSpec("domain-guide", "directory", "references", null, null);
		AgentSpec spec = specDeclaringReferences(List.of(declaration));

		new AgentSpecWriter().write(spec, dir);
		AgentSpec readBack = new AgentSpecReader().read(dir);

		assertThat(readBack).isEqualTo(spec);
		assertThat(readBack.step("noteItDown").references()).containsExactly(declaration);

		String stepFile = Files.readString(dir.resolve("steps/noteItDown.yml"));
		assertThat(stepFile).contains("name: \"domain-guide\"")
			.contains("kind: \"directory\"")
			.contains("path: \"references\"");

		Path rewritten = dir.resolve("rewritten");
		new AgentSpecWriter().write(readBack, rewritten);
		assertThat(Files.readString(rewritten.resolve("steps/noteItDown.yml"))).isEqualTo(stepFile);
		assertThat(new AgentSpecReader().read(rewritten).step("noteItDown").references()).containsExactly(declaration);
	}

	@Test
	void aSwitchWrittenAsAStringIsRefusedAtParseTimeRatherThanReadAsOff(@TempDir Path dir) throws Exception {
		AgentSpec spec = specDeclaringReferences(
				List.of(new ReferenceSpec("domain-guide", "directory", "references", null, null)));
		new AgentSpecWriter().write(spec, dir);

		Path step = dir.resolve("steps/noteItDown.yml");
		Files.writeString(step,
				Files.readString(step).replace("kind: \"directory\"", "kind: \"directory\"\n    scripts: \"true\""));

		assertThatThrownBy(() -> new AgentSpecReader().read(dir)).hasMessageContaining("scripts");
	}

	@Test
	void writesNoReferencesForAStepThatDeclaresNone(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(SampleAgentSpecs.explainer(), dir);

		assertThat(new AgentSpecReader().read(dir).steps()).allMatch((step) -> step.references().isEmpty());
	}

	@Test
	void roundTripsAStepThatDeclaresModelOptionsAndTools(@TempDir Path dir) throws Exception {
		AgentSpec spec = specDeclaringModelOptions();

		new AgentSpecWriter().write(spec, dir);
		AgentSpec readBack = new AgentSpecReader().read(dir);

		assertThat(readBack).isEqualTo(spec);
		assertThat(readBack.step("noteItDown").llm().model()).isEqualTo("gpt-4o-mini");
		assertThat(readBack.step("noteItDown").tools()).containsExactly("search_web", "fetch_page");

		// Rewrite from what was READ and check the step file: the keys must be on disk
		// after the re-write, not only in the model.
		Path rewritten = dir.resolve("rewritten");
		new AgentSpecWriter().write(readBack, rewritten);

		String stepFile = Files.readString(rewritten.resolve("steps/noteItDown.yml"));
		assertThat(stepFile).contains("llm:")
			.contains("gpt-4o-mini")
			.contains("temperature")
			.contains("tools:")
			.contains("search_web")
			.contains("fetch_page");
		assertThat(new AgentSpecReader().read(rewritten).step("noteItDown")).isEqualTo(spec.step("noteItDown"));
	}

	@Test
	void writesNoModelOptionsOrToolsForAStepThatDeclaresNone(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(SampleAgentSpecs.explainer(), dir);

		assertThat(Files.readString(dir.resolve("steps/extractTopic.yml"))).doesNotContain("llm:")
			.doesNotContain("tools:");
	}

	@Test
	void roundTripsAStepThatDeclaresSubagents(@TempDir Path dir) throws Exception {
		AgentSpec spec = specDeclaringSubagents();

		new AgentSpecWriter().write(spec, dir);
		AgentSpec readBack = new AgentSpecReader().read(dir);

		assertThat(readBack).isEqualTo(spec);
		assertThat(readBack.step("noteItDown").subagents()).containsExactly(
				new SubagentSpec("star-news-finder", "StarPerson"), new SubagentSpec("revise-story", null));

		// Rewrite from what was READ and check the step file: the keys must be on disk
		// after the re-write, not only in the model.
		Path rewritten = dir.resolve("rewritten");
		new AgentSpecWriter().write(readBack, rewritten);

		String stepFile = Files.readString(rewritten.resolve("steps/noteItDown.yml"));
		assertThat(stepFile).contains("subagents:")
			.contains("star-news-finder")
			.contains("StarPerson")
			.contains("revise-story");
		assertThat(new AgentSpecReader().read(rewritten).step("noteItDown").subagents())
			.isEqualTo(spec.step("noteItDown").subagents());
	}

	@Test
	void writesNoSubagentsForAStepThatDeclaresNone(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(SampleAgentSpecs.explainer(), dir);

		assertThat(Files.readString(dir.resolve("steps/extractTopic.yml"))).doesNotContain("subagents:");
	}

	@Test
	void roundTripsAFormStep(@TempDir Path dir) throws Exception {
		AgentSpec spec = specDeclaringFormStep();

		new AgentSpecWriter().write(spec, dir);
		AgentSpec readBack = new AgentSpecReader().read(dir);

		assertThat(readBack).isEqualTo(spec);
		assertThat(readBack.steps()).isEmpty();
		assertThat(readBack.formSteps()).hasSize(1);
		FormStepSpec form = readBack.formSteps().get(0);
		assertThat(form.stepType()).isEqualTo(FormStepSpec.STEP_TYPE);
		assertThat(form.name()).isEqualTo("approveSetpoints");
		assertThat(form.instruction()).isEqualTo("Approve the setpoints");
		assertThat(form.outputTypeName()).isEqualTo("SetpointApproval");

		// Rewrite from what was READ and check the step file: the form keys must be on
		// disk after the re-write, not only in the model.
		Path rewritten = dir.resolve("rewritten");
		new AgentSpecWriter().write(readBack, rewritten);

		String stepFile = Files.readString(rewritten.resolve("steps/approveSetpoints.yml"));
		assertThat(stepFile).contains("instruction:")
			.contains("Approve the setpoints")
			.contains("outputTypeName:")
			.contains("SetpointApproval");
	}

	@Test
	void roundTripsAGoalThatDeclaresExportKeys(@TempDir Path dir) throws Exception {
		AgentSpec spec = specDeclaringExportKeys();

		new AgentSpecWriter().write(spec, dir);
		AgentSpec readBack = new AgentSpecReader().read(dir);

		assertThat(readBack).isEqualTo(spec);
		GoalStepSpec goal = readBack.goal();
		assertThat(goal.remote()).isTrue();
		assertThat(goal.exportName()).isEqualTo("researchTool");
		assertThat(goal.startingInputTypeNames()).containsExactly("ResearchSubject");

		// Rewrite from what was READ and check the goal file: the keys must be on disk
		// after the re-write, not only in the model.
		Path rewritten = dir.resolve("rewritten");
		new AgentSpecWriter().write(readBack, rewritten);

		String goalFile = Files.readString(rewritten.resolve("goal.yml"));
		assertThat(goalFile).contains("remote:")
			.contains("exportName:")
			.contains("startingInputTypeNames:")
			.contains("researchTool")
			.contains("ResearchSubject");
	}

	@Test
	void writesNoExportKeysForAPlainGoal(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(SampleAgentSpecs.explainer(), dir);

		String goalFile = Files.readString(dir.resolve("goal.yml"));
		assertThat(goalFile).doesNotContain("remote:")
			.doesNotContain("exportName:")
			.doesNotContain("startingInputTypeNames:");
	}

	@Test
	void roundTripsASampleInputOnTheManifest(@TempDir Path dir) throws Exception {
		AgentSpec base = SampleAgentSpecs.singleStep();
		AgentSpec spec = new AgentSpec(new AgentSpecManifest(base.manifest().name(), base.manifest().version(), null,
				null, "Explain how CRISPR works to a curious ten-year-old"), base.goal(), base.steps(), base.types());

		new AgentSpecWriter().write(spec, dir);

		String manifestFile = Files.readString(dir.resolve("manifest.yml"));
		assertThat(manifestFile).contains("sampleInput:");
		assertThat(new AgentSpecReader().read(dir)).isEqualTo(spec);
	}

	@Test
	void omitsTheSampleInputWhenTheSpecDeclaresNone(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(SampleAgentSpecs.explainer(), dir);

		assertThat(Files.readString(dir.resolve("manifest.yml"))).doesNotContain("sampleInput");
	}

	@Test
	void roundTripsAgentLevelGuardrailsOnTheManifest(@TempDir Path dir) throws Exception {
		List<GuardrailSpec> rails = List.of(
				new GuardrailSpec("deterministic", "reply", "secrets", "sk-abc123", null, null, "CRITICAL"),
				new GuardrailSpec("model-based", "reply", "policy", null, "Check if the reply violates company policy.",
						null, "WARNING"));
		GoalStepSpec goal = new GoalStepSpec("goal", "notesTaken", "Notes have been taken",
				SampleAgentSpecs.BACKGROUND_MESSAGE, true);
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "noteItDown", "Take notes down",
				List.of(SampleAgentSpecs.USER_INPUT), SampleAgentSpecs.BACKGROUND_MESSAGE,
				"Take notes on: {{userInput.content}}", null, null, null, null, null, null, null, null);
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("notes", "1.0.0", null, null, null, rails), goal, null,
				List.of(step), List.of(), List.of(), rails);

		new AgentSpecWriter().write(spec, dir);

		String manifestFile = Files.readString(dir.resolve("manifest.yml"));
		assertThat(manifestFile).contains("guardrails:");
		AgentSpec readBack = new AgentSpecReader().read(dir);
		assertThat(readBack.guardrails()).isEqualTo(rails);
		assertThat(readBack).isEqualTo(spec);

		// Rewrite from what was READ and compare the manifest bytes: the rails must be
		// on disk after the re-write, not only in the model.
		Path rewritten = dir.resolve("rewritten");
		new AgentSpecWriter().write(readBack, rewritten);
		assertThat(Files.readString(rewritten.resolve("manifest.yml"))).isEqualTo(manifestFile);
		assertThat(new AgentSpecReader().read(rewritten).guardrails()).isEqualTo(rails);
	}

	@Test
	void roundTripsGuardrailsDeclaredOnlyOnTheManifest(@TempDir Path dir) throws Exception {
		List<GuardrailSpec> rails = List
			.of(new GuardrailSpec("deterministic", "reply", "secrets", "sk-abc123", null, null, "CRITICAL"));
		GoalStepSpec goal = new GoalStepSpec("goal", "notesTaken", "Notes have been taken",
				SampleAgentSpecs.BACKGROUND_MESSAGE, true);
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "noteItDown", "Take notes down",
				List.of(SampleAgentSpecs.USER_INPUT), SampleAgentSpecs.BACKGROUND_MESSAGE,
				"Take notes on: {{userInput.content}}", null, null, null, null, null, null, null, null);
		// The convenience constructor carries no guardrail list of its own: the spec
		// must still answer the manifest's declarations, or the write drops them.
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("notes", "1.0.0", null, null, null, rails), goal, null,
				List.of(step), List.of());

		new AgentSpecWriter().write(spec, dir);

		String manifestFile = Files.readString(dir.resolve("manifest.yml"));
		assertThat(manifestFile).contains("guardrails:").contains("sk-abc123");
		AgentSpec readBack = new AgentSpecReader().read(dir);
		assertThat(readBack.guardrails()).isEqualTo(rails);
		assertThat(readBack).isEqualTo(spec);
	}

	@Test
	void serializedGuardrailEntriesCarryOnlyTheDeclaredKeys(@TempDir Path dir) throws Exception {
		List<GuardrailSpec> rails = List.of(new GuardrailSpec("model-based", "typed-object", "hallucination",
				"sk-abc123", "Is the claim grounded in the sources?", "amount > 0", "INFO"));
		GoalStepSpec goal = new GoalStepSpec("goal", "notesTaken", "Notes have been taken",
				SampleAgentSpecs.BACKGROUND_MESSAGE, true);
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "noteItDown", "Take notes down",
				List.of(SampleAgentSpecs.USER_INPUT), SampleAgentSpecs.BACKGROUND_MESSAGE,
				"Take notes on: {{userInput.content}}", null, null, null, null, null, null, null, null);
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("notes", "1.0.0", null, null, null, rails), goal, null,
				List.of(step), List.of());

		new AgentSpecWriter().write(spec, dir);

		Map<String, Object> manifest = Yaml.mapper()
			.readValue(Files.readString(dir.resolve("manifest.yml")), Map.class);
		List<?> entries = (List<?>) manifest.get("guardrails");
		assertThat(entries).hasSize(1);
		Set<String> keys = new TreeSet<>();
		((Map<?, ?>) entries.get(0)).keySet().forEach((key) -> keys.add(String.valueOf(key)));
		assertThat(keys).containsExactly("concern", "expression", "kind", "pattern", "prompt", "severity", "target");
	}

	@Test
	void roundTripsStepLevelGuardrailsOnTheStepFile(@TempDir Path dir) throws Exception {
		List<GuardrailSpec> rails = List
			.of(new GuardrailSpec("deterministic", "side-effect", "permissions", null, null, "rm -rf /", "ERROR"));
		GoalStepSpec goal = new GoalStepSpec("goal", "notesTaken", "Notes have been taken",
				SampleAgentSpecs.BACKGROUND_MESSAGE, true);
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "noteItDown", "Take notes down",
				List.of(SampleAgentSpecs.USER_INPUT), SampleAgentSpecs.BACKGROUND_MESSAGE,
				"Take notes on: {{userInput.content}}", null, null, null, null, null, null, null, null, null, null,
				null, rails);
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("notes", "1.0.0"), goal, null, List.of(step), List.of(),
				List.of(), null);

		new AgentSpecWriter().write(spec, dir);
		AgentSpec readBack = new AgentSpecReader().read(dir);

		assertThat(readBack).isEqualTo(spec);
		assertThat(readBack.step("noteItDown").guardrails()).containsExactlyElementsOf(rails);

		// Rewrite from what was READ and compare the step file bytes: the rails must be
		// on disk after the re-write, not only in the model.
		Path rewritten = dir.resolve("rewritten");
		new AgentSpecWriter().write(readBack, rewritten);
		assertThat(Files.readString(rewritten.resolve("steps/noteItDown.yml")))
			.isEqualTo(Files.readString(dir.resolve("steps/noteItDown.yml")));
		assertThat(new AgentSpecReader().read(rewritten).step("noteItDown").guardrails())
			.containsExactlyElementsOf(rails);
	}

	@Test
	void omitsGuardrailsWhenTheSpecDeclaresNone(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(SampleAgentSpecs.explainer(), dir);

		assertThat(Files.readString(dir.resolve("manifest.yml"))).doesNotContain("guardrails");
	}

	@Test
	void ignoresANonFormatEntrySittingInsideSteps(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(SampleAgentSpecs.singleStep(), dir);
		Files.createDirectories(dir.resolve("steps/trap.yml"));
		Files.writeString(dir.resolve("steps/notes.txt"), "not a step");

		AgentSpec readBack = new AgentSpecReader().read(dir);

		assertThat(readBack.steps()).hasSize(1);
		assertThat(readBack.steps().get(0).name()).isEqualTo("say");
	}

	@Test
	void aRewriteLeavesASubdirectoryOfStepsAlone(@TempDir Path dir) throws Exception {
		AgentSpecWriter writer = new AgentSpecWriter();
		writer.write(SampleAgentSpecs.explainer(), dir);
		Files.createDirectories(dir.resolve("steps/leftover"));
		Files.writeString(dir.resolve("steps/leftover/note.txt"), "mine");

		writer.write(SampleAgentSpecs.explainer(), dir);

		assertThat(Files.isRegularFile(dir.resolve("steps/leftover/note.txt"))).isTrue();
	}

	private static AgentSpec specDeclaringReferences(String... references) {
		return specDeclaringReferences(Arrays.stream(references).map(ReferenceSpec::of).toList());
	}

	private static AgentSpec specDeclaringReferences(List<ReferenceSpec> references) {
		GoalStepSpec goal = new GoalStepSpec("goal", "notesTaken", "Notes have been taken",
				SampleAgentSpecs.BACKGROUND_MESSAGE, true);
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "noteItDown", "Take notes down",
				List.of(SampleAgentSpecs.USER_INPUT), SampleAgentSpecs.BACKGROUND_MESSAGE,
				"Take notes on: {{userInput.content}}", null, null, null, null, null, null, null, references);
		return new AgentSpec(new AgentSpecManifest("notes", "1.0.0"), goal, List.of(step), List.of());
	}

	private static AgentSpec specDeclaringModelOptions() {
		GoalStepSpec goal = new GoalStepSpec("goal", "notesTaken", "Notes have been taken",
				SampleAgentSpecs.BACKGROUND_MESSAGE, true);
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "noteItDown", "Take notes down",
				List.of(SampleAgentSpecs.USER_INPUT), SampleAgentSpecs.BACKGROUND_MESSAGE,
				"Take notes on: {{userInput.content}}", null, null, null, null, null, null, null, List.of(),
				new LlmSpec("gpt-4o-mini", "best", 0.2, null, 512, null, null, null, "low"),
				List.of("search_web", "fetch_page"), null, null);
		return new AgentSpec(new AgentSpecManifest("notes", "1.0.0"), goal, null, List.of(step), List.of(), List.of(),
				null);
	}

	private static AgentSpec specDeclaringSubagents() {
		GoalStepSpec goal = new GoalStepSpec("goal", "notesTaken", "Notes have been taken",
				SampleAgentSpecs.BACKGROUND_MESSAGE, true);
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "noteItDown", "Take notes down",
				List.of(SampleAgentSpecs.USER_INPUT), SampleAgentSpecs.BACKGROUND_MESSAGE,
				"Take notes on: {{userInput.content}}", null, null, null, null, null, null, null, null, null, null,
				List.of(new SubagentSpec("star-news-finder", "StarPerson"), new SubagentSpec("revise-story", null)),
				null);
		return new AgentSpec(new AgentSpecManifest("notes", "1.0.0"), goal, null, List.of(step), List.of(), List.of(),
				null);
	}

	private static AgentSpec specDeclaringFormStep() {
		GoalStepSpec goal = new GoalStepSpec("goal", "setpointsApproved", "The setpoints are approved",
				SampleAgentSpecs.BACKGROUND_MESSAGE, true);
		FormStepSpec form = FormStepSpec.form("approveSetpoints", "Approve the setpoints", "Approve the setpoints",
				"SetpointApproval");
		return new AgentSpec(new AgentSpecManifest("notes", "1.0.0"), goal, null, List.of(), List.of(form), List.of(),
				null);
	}

	private static AgentSpec specDeclaringExportKeys() {
		GoalStepSpec goal = new GoalStepSpec("goal", "performResearch", "Research has been performed", "ResearchReport",
				true, true, "researchTool", List.of("ResearchSubject"));
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "extractSubject", "Extract the subject",
				List.of(SampleAgentSpecs.USER_INPUT), "ResearchSubject",
				"Extract the subject from: {{userInput.content}}", null, null, null, null, null, null, null, null);
		return new AgentSpec(new AgentSpecManifest("notes", "1.0.0"), goal, List.of(step), List.of());
	}

}
