/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.validation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.GuardrailSpec;
import org.iromu.embabel.smith.specformat.model.PropertyDef;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSpecStepKeyTest {

	private final AgentSpecValidator validator = new AgentSpecValidator();

	// --- a spec written by the format is clean -------------------------------

	@Test
	void acceptsEveryKeyTheWriterItselfEmits(@TempDir Path dir) throws Exception {
		// The both-directions half: if this reported anything, the check would be firing
		// on every spec this repo writes. It caught exactly one such key when it was
		// first
		// run —
		// the goal file's derived "exported" — which is why it is pinned here.
		write(spec(), dir);

		ValidationResult result = validator.validate(dir);

		assertThat(result.issues()).isEmpty();
		assertThat(Files.readString(dir.resolve("goal.yml"))).doesNotContain("exported:");
	}

	// --- a mistyped key ------------------------------------------------------

	@Test
	void reportsAMistypedKeyAsUnrecognizedNamingTheStepAndTheKey(@TempDir Path dir) throws Exception {
		write(spec(), dir);
		appendToStep(dir, "toolgroupz:\n  - file\n");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("UNKNOWN_STEP_KEY");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("toolgroupz");
		assertThat(issues.get(0).location()).isEqualTo("steps/actOnIt.yml");
	}

	// --- an invented control key ---------------------------------------------

	@Test
	void refusesAnInventedApprovalKey(@TempDir Path dir) throws Exception {
		// The case the format must not have: a step key that reads as "wait for a person"
		// while the runtime has no pause and no resume surface at all.
		write(spec(), dir);
		appendToStep(dir, "requires-approval: true\n");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("UNKNOWN_STEP_KEY");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("requires-approval").contains("doing nothing");
	}

	@Test
	void refusesAnInventedRetryCountKey(@TempDir Path dir) throws Exception {
		write(spec(), dir);
		appendToStep(dir, "retry: 3\n");

		assertThat(validator.validate(dir).issuesWithCode("UNKNOWN_STEP_KEY")).hasSize(1);
	}

	@Test
	void refusesAFlowKeyTheFormatHasNoConstructFor(@TempDir Path dir) throws Exception {
		// No loop construct exists, so a repeat key would be read, dropped, and left
		// looking
		// like a configured iteration.
		write(spec(), dir);
		appendToStep(dir, "repeat: until_done\n");

		assertThat(validator.validate(dir).issuesWithCode("UNKNOWN_STEP_KEY")).hasSize(1);
	}

	@Test
	void keepsANonYamlFileOutOfTheStepKeyCheck(@TempDir Path dir) throws Exception {
		write(spec(), dir);
		Files.writeString(dir.resolve("steps/scratch.txt"), "scratchKey: 1\n");

		ValidationResult result = validator.validate(dir);

		assertThat(result.issuesWithCode("UNKNOWN_STEP_KEY")).isEmpty();
		assertThat(result.isValid()).isTrue();
	}

	@Test
	void reportsAnUnknownKeyInGoalFileToo(@TempDir Path dir) throws Exception {
		write(spec(), dir);
		Files.writeString(dir.resolve("goal.yml"),
				Files.readString(dir.resolve("goal.yml")) + "on_approval: escalate\n");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("UNKNOWN_STEP_KEY");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).location()).isEqualTo("goal.yml");
	}

	// --- manifest keys -------------------------------------------------------

	@Test
	void refusesAMisspelledAgentLevelKeyOnTheManifest(@TempDir Path dir) throws Exception {
		// The case the manifest key set exists for: "guardrail" instead of "guardrails"
		// is dropped by the databind layer in silence, so the declaration reads as
		// configured while doing nothing.
		write(spec(), dir);
		Files.writeString(dir.resolve("manifest.yml"),
				Files.readString(dir.resolve("manifest.yml")) + "guardrail:\n  - kind: deterministic\n");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("MANIFEST_UNKNOWN_KEY");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("guardrail");
		assertThat(issues.get(0).location()).isEqualTo("manifest.yml");
	}

	@Test
	void acceptsAManifestCarryingEveryComponentTheWriterEmits(@TempDir Path dir) throws Exception {
		// The both-directions half for the manifest key set: a manifest carrying every
		// component the writer has must be clean, or the check would fire on every spec
		// this repo writes.
		AgentSpecManifest manifest = new AgentSpecManifest("keycheck", "1.0.0", "GOAP", "gpt-4o-mini", "Work on it",
				List.of(new GuardrailSpec("deterministic", "reply", "secrets", "sk-", null, null, "CRITICAL")));
		GoalStepSpec goal = new GoalStepSpec("goal", "workDone", "The work is done",
				SampleAgentSpecs.BACKGROUND_MESSAGE, true);
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "actOnIt", "Do the thing",
				List.of(SampleAgentSpecs.USER_INPUT), SampleAgentSpecs.BACKGROUND_MESSAGE,
				"Work on: {{userInput.content}}", null, null, null, null, null, null, null, List.of());
		AgentSpec spec = new AgentSpec(manifest, goal, null, List.of(step), List.of(), List.of(),
				manifest.guardrails());
		write(spec, dir);

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isTrue();
		assertThat(result.issues()).isEmpty();
	}

	// --- keys the format implements ------------------------------------------

	@Test
	void treatsStepModelOptionsAndToolsAsImplementedKeys(@TempDir Path dir) throws Exception {
		// llm and tools are components of the model the writer emits, so a spec carrying
		// them is neither refused nor advised away.
		write(spec(), dir);
		appendToStep(dir, "llm:\n  model: pinned\n  temperature: 0.2\n\ntools:\n  - search_web\n");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isTrue();
		assertThat(result.issuesWithCode("KEY_NOT_PRESERVED_ON_REWRITE")).isEmpty();
		assertThat(result.issuesWithCode("UNKNOWN_STEP_KEY")).isEmpty();
	}

	@Test
	void treatsGoalExportDeclarationsAsImplementedKeys(@TempDir Path dir) throws Exception {
		// remote, exportName and startingInputTypeNames are components of the model the
		// writer emits, so a goal carrying them is neither refused nor advised away.
		GoalStepSpec goal = new GoalStepSpec("goal", "workDone", "The work is done",
				SampleAgentSpecs.BACKGROUND_MESSAGE, true, true, "workDoneTool", List.of("WorkItem"));
		DynamicTypeDef workItem = new DynamicTypeDef("WorkItem", "the work",
				List.of(new PropertyDef("topic", "string", "what")), List.of(), true);
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "doIt", "Do the thing",
				List.of(SampleAgentSpecs.USER_INPUT), "WorkItem", "Work on: {{userInput.content}}", null, null, null,
				null, null, null, null, List.of());
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("keycheck", "1.0.0"), goal, List.of(step),
				List.of(workItem));
		write(spec, dir);

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isTrue();
		assertThat(result.issues()).isEmpty();
	}

	// --- a key that survives staging but not a rewrite -----------------------

	@Test
	void reportsAKeyTheWriterNeverEmitsAsNotPreserved(@TempDir Path dir) throws Exception {
		// Upstream's action-step model carries export; the runtime stages the step file
		// verbatim, so it reaches upstream and is honored at deploy. This repo's writer
		// serializes the model, which has none of it, so a studio save or a builder
		// repair loses the declaration silently.
		write(spec(), dir);
		appendToStep(dir, "export: [thing]\n");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).as("'export' must not refuse the spec").isTrue();
		List<ValidationIssue> issues = result.issuesWithCode("KEY_NOT_PRESERVED_ON_REWRITE");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("export").contains("rewrite");
		assertThat(issues.get(0).severity()).isEqualTo(ValidationIssue.Severity.ADVISORY);
		// It is not an unknown key, so the refusal above must stay silent about it.
		assertThat(result.issuesWithCode("UNKNOWN_STEP_KEY")).isEmpty();
	}

	@Test
	void givesTwoDifferentSentencesForAnInventedKeyAndAnUnpreservedOne(@TempDir Path dir) throws Exception {
		// The reports are different sentences, not one report with two labels: one names
		// a key the format does not implement, the other names a key a rewrite will
		// drop.
		write(spec(), dir);
		appendToStep(dir, "requires-approval: true\nexport: [pinned]\n");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("UNKNOWN_STEP_KEY")).hasSize(1);
		assertThat(result.issuesWithCode("KEY_NOT_PRESERVED_ON_REWRITE")).hasSize(1);
		String invented = result.issuesWithCode("UNKNOWN_STEP_KEY").get(0).message();
		String unpreserved = result.issuesWithCode("KEY_NOT_PRESERVED_ON_REWRITE").get(0).message();
		assertThat(invented).contains("not a key the agent spec format implements").doesNotContain("rewrite");
		assertThat(unpreserved).contains("will not survive a rewrite").doesNotContain("not a key");
	}

	// --- fixtures ------------------------------------------------------------

	private static void write(AgentSpec spec, Path dir) throws IOException {
		new AgentSpecWriter().write(spec, dir);
	}

	private static void appendToStep(Path dir, String lines) throws IOException {
		Files.writeString(dir.resolve("steps/actOnIt.yml"), lines, java.nio.file.StandardOpenOption.APPEND);
	}

	private static AgentSpec spec() {
		GoalStepSpec goal = new GoalStepSpec("goal", "workDone", "The work is done",
				SampleAgentSpecs.BACKGROUND_MESSAGE, true);
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "actOnIt", "Do the thing",
				List.of(SampleAgentSpecs.USER_INPUT), SampleAgentSpecs.BACKGROUND_MESSAGE,
				"Work on: {{userInput.content}}", null, null, null, null, null, null, null, List.of());
		return new AgentSpec(new AgentSpecManifest("keycheck", "1.0.0"), goal, List.of(step), List.of());
	}

}
