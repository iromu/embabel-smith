/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.validation;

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
import org.iromu.embabel.smith.specformat.model.ReferenceSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies task 1.3: the validator accepts a well-formed spec and rejects specs with
 * structural faults (dangling type reference, non-exported goal, unbound prompt
 * reference, a declared input the prompt never interpolates, bad layout).
 */
class AgentSpecValidatorTest {

	private final AgentSpecValidator validator = new AgentSpecValidator();

	private static final String USER_INPUT = "com.embabel.agent.domain.io.UserInput";

	private static final String BACKGROUND_MESSAGE = "com.embabel.agent.spec.model.BackgroundMessage";

	@Test
	void acceptsAWellFormedSpec() {
		ValidationResult result = validator.validate(SampleAgentSpecs.explainer());

		assertThat(result.isValid()).isTrue();
		assertThat(result.issues()).isEmpty();
	}

	@Test
	void rejectsADanglingOutputTypeReference() {
		ActionStepSpec step = ActionStepSpec.action("broken", "step", List.of(USER_INPUT), "NonexistentType",
				"Say: {{userInput.content}}");
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), exportedGoal(), List.of(step), List.of());

		ValidationResult result = validator.validate(spec);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("DANGLING_TYPE_REF")).isNotEmpty();
		assertThat(result.issues()).anyMatch(i -> i.message().contains("NonexistentType"));
	}

	@Test
	void rejectsADanglingInputTypeReference() {
		ActionStepSpec step = ActionStepSpec.action("broken", "step", List.of("GhostType"), BACKGROUND_MESSAGE,
				"Say: {{ghostType.x}}");
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), exportedGoal(), List.of(step), List.of());

		ValidationResult result = validator.validate(spec);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issues())
			.anyMatch(i -> i.code().equals("DANGLING_TYPE_REF") && i.message().contains("GhostType"));
	}

	@Test
	void rejectsANonExportedGoal() {
		GoalStepSpec notExported = new GoalStepSpec("goal", "g", "A goal", BACKGROUND_MESSAGE, false);
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), notExported, List.of(), List.of());

		ValidationResult result = validator.validate(spec);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("GOAL_NOT_EXPORTED")).isNotEmpty();
	}

	@Test
	void rejectsAPromptThatReferencesAnUndeclaredInput() {
		ActionStepSpec step = ActionStepSpec.action("s", "step", List.of(USER_INPUT), BACKGROUND_MESSAGE,
				"Hello {{someone.name}}");
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), exportedGoal(), List.of(step), List.of());

		ValidationResult result = validator.validate(spec);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("PROMPT_UNDECLARED_INPUT")).isNotEmpty();
	}

	@Test
	void rejectsAPromptThatReferencesAnUnknownProperty() {
		DynamicTypeDef brief = new DynamicTypeDef("TopicBrief", "brief",
				List.of(new PropertyDef("topic", "string", "what")), List.of(), true);
		ActionStepSpec step = ActionStepSpec.action("s", "step", List.of("TopicBrief"), BACKGROUND_MESSAGE,
				"About {{topicBrief.nonexistent}}");
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), exportedGoal(), List.of(step), List.of(brief));

		ValidationResult result = validator.validate(spec);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("PROMPT_UNKNOWN_PROPERTY")).isNotEmpty();
	}

	@Test
	void rejectsAStepWhosePromptCannotSeeItsDeclaredInput() {
		// The POC 27 shape: the step declares UserInput, but its prompt is a fixed block
		// of policy text that names no variable, so the literal-template render sends the
		// same request whatever the user asked.
		ActionStepSpec step = ActionStepSpec.action("detect", "step detect", List.of("UserInput"), BACKGROUND_MESSAGE,
				"POLICY b27-inner-seed TRIGGER diff-mention THEN severity high");
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), exportedGoal(), List.of(step), List.of());

		ValidationResult result = validator.validate(spec);

		List<ValidationIssue> rejects = result.issuesWithCode("PROMPT_IGNORES_DECLARED_INPUT");
		assertThat(rejects).hasSize(1);
		assertThat(rejects.get(0).message()).contains("detect");
		assertThat(rejects.get(0).location()).isEqualTo("steps/detect.yml");
	}

	@Test
	void acceptsAStepThatInterpolatesItsDeclaredInputByProperty() {
		// The shape of agent-specs/explainer/steps/writeExplainer.yml: the input is
		// interpolated through its properties rather than as a bare variable.
		DynamicTypeDef brief = topicBrief();
		ActionStepSpec step = ActionStepSpec.action("writeExplainer", "step", List.of("TopicBrief"), BACKGROUND_MESSAGE,
				"About: {{topicBrief.topic}}\nAudience: {{topicBrief.audience}}\nTone: {{topicBrief.tone}}");
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), exportedGoal(), List.of(step), List.of(brief));

		assertThat(validator.validate(spec).isValid()).isTrue();
	}

	@Test
	void acceptsAStepThatIgnoresOneOfSeveralInputs() {
		// The rule is "names none of them", not "names every one of them": a step may
		// declare an input it does not interpolate, so a deliberate fixed-output step
		// that also carries a binding is not rejected.
		DynamicTypeDef brief = topicBrief();
		ActionStepSpec step = ActionStepSpec.action("writeExplainer", "step", List.of(USER_INPUT, "TopicBrief"),
				BACKGROUND_MESSAGE, "Write an explainer about {{topicBrief.topic}}");
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), exportedGoal(), List.of(step), List.of(brief));

		assertThat(validator.validate(spec).isValid()).isTrue();
	}

	@Test
	void acceptsAFixedOutputStepThatDeclaresNoInput() {
		// A generator with nothing to interpolate declares nothing, so the rule's
		// precondition is not met.
		ActionStepSpec step = ActionStepSpec.action("announce", "step", List.of(), BACKGROUND_MESSAGE,
				"Say that the build finished.");
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), exportedGoal(), List.of(step), List.of());

		assertThat(validator.validate(spec).isValid()).isTrue();
	}

	@Test
	void rejectsASpecMissingItsGoalOnDisk(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(SampleAgentSpecs.explainer(), dir);
		Files.delete(dir.resolve("goal.yml"));

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("LAYOUT_MISSING_GOAL")).isNotEmpty();
	}

	@Test
	void validatesASpecWrittenToDiskEndToEnd(@TempDir Path dir) throws Exception {
		Path written = new AgentSpecWriter().write(SampleAgentSpecs.explainer(), dir);

		assertThat(validator.validate(written).isValid()).isTrue();
	}

	@Test
	void validatesASpecDeclaringGuardrails(@TempDir Path dir) throws Exception {
		List<GuardrailSpec> guardrails = List.of(
				new GuardrailSpec("deterministic", "reply", "secrets", "sk-abc123", null, null, "CRITICAL"),
				new GuardrailSpec("model-based", "reply", "policy", null, "Check company policy.", null, "WARNING"));
		ActionStepSpec step = ActionStepSpec.action("s", "step", List.of(USER_INPUT), BACKGROUND_MESSAGE,
				"Say: {{userInput.content}}");
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), exportedGoal(), null, List.of(step), List.of(),
				List.of(), guardrails);

		Path written = new AgentSpecWriter().write(spec, dir);

		assertThat(Files.readString(written.resolve("manifest.yml"))).contains("guardrails:");
		assertThat(validator.validate(written).isValid()).isTrue();
	}

	@Test
	void acceptsGuardrailsAtBothScopesWhenTheyNameOwnedValues() {
		List<GuardrailSpec> agentRails = List.of(
				new GuardrailSpec("model-based", "typed-object", "hallucination", null,
						"Is the claim grounded in the sources?", null, "INFO"),
				new GuardrailSpec("deterministic", "side-effect", "calculation", null, null, "total > 100", null));
		List<GuardrailSpec> stepRails = List.of(
				new GuardrailSpec("deterministic", "reply", "secrets", "sk-abc123", null, null, "CRITICAL"),
				new GuardrailSpec("model-based", "reply", "policy", null, "Check company policy.", null, "ERROR"),
				new GuardrailSpec("deterministic", "typed-object", "other", null, null, null, "WARNING"));
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "s", "step", List.of(USER_INPUT),
				BACKGROUND_MESSAGE, "Say: {{userInput.content}}", null, null, null, null, null, null, null, null, null,
				null, null, stepRails);
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), exportedGoal(), null, List.of(step), List.of(),
				List.of(), agentRails);

		ValidationResult result = validator.validate(spec);

		assertThat(result.isValid()).isTrue();
		assertThat(result.issues()).isEmpty();
	}

	@Test
	void rejectsAGuardrailWithAnUnknownKind() {
		AgentSpec spec = specWithAgentGuardrails(new GuardrailSpec("regex", "reply", "secrets", "sk-", null, null));

		ValidationResult result = validator.validate(spec);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("GUARDRAIL_UNKNOWN_KIND");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("regex");
		assertThat(issues.get(0).location()).isEqualTo("manifest.yml");
	}

	@Test
	void rejectsAGuardrailWithAnUnknownTarget() {
		AgentSpec spec = specWithAgentGuardrails(
				new GuardrailSpec("deterministic", "database", "secrets", "sk-", null, null));

		ValidationResult result = validator.validate(spec);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("GUARDRAIL_UNKNOWN_TARGET");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("database");
		assertThat(issues.get(0).location()).isEqualTo("manifest.yml");
	}

	@Test
	void rejectsAGuardrailWithAnUnknownConcern() {
		AgentSpec spec = specWithAgentGuardrails(
				new GuardrailSpec("deterministic", "reply", "vibes", null, null, null));

		ValidationResult result = validator.validate(spec);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("GUARDRAIL_UNKNOWN_CONCERN");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("vibes");
		assertThat(issues.get(0).location()).isEqualTo("manifest.yml");
	}

	@Test
	void rejectsAGuardrailWithAMisspelledSeverity() {
		// The blocker the check exists for: a lowercase "critical" would read as a
		// severity the runtime does not recognize as blocking, silently disabling the
		// halt the declaration asked for.
		AgentSpec spec = specWithAgentGuardrails(
				new GuardrailSpec("deterministic", "reply", "secrets", "sk-", null, null, "critical"));

		ValidationResult result = validator.validate(spec);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("GUARDRAIL_UNKNOWN_SEVERITY");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("critical");
		assertThat(issues.get(0).location()).isEqualTo("manifest.yml");
	}

	@Test
	void rejectsAStepLevelGuardrailNamingAValueTheFormatDoesNotOwn() {
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "s", "step", List.of(USER_INPUT),
				BACKGROUND_MESSAGE, "Say: {{userInput.content}}", null, null, null, null, null, null, null, null, null,
				null, null, List.of(new GuardrailSpec("statistical", "reply", "secrets", null, null, null, null)));
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), exportedGoal(), null, List.of(step), List.of(),
				List.of(), null);

		ValidationResult result = validator.validate(spec);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("GUARDRAIL_UNKNOWN_KIND");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("statistical");
		assertThat(issues.get(0).location()).isEqualTo("steps/s.yml");
	}

	@Test
	void rejectsAGuardrailSeverityOutsideTheOwnedSeveritiesOnDisk(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(SampleAgentSpecs.singleStep(), dir);
		Files.writeString(dir.resolve("manifest.yml"), """
				name: trivial
				version: "0.1.0"
				guardrails:
				  - kind: deterministic
				    target: reply
				    concern: secrets
				    pattern: "sk-abc123"
				    severity: critical
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("GUARDRAIL_UNKNOWN_SEVERITY");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("critical");
		assertThat(issues.get(0).location()).isEqualTo("manifest.yml");
	}

	@Test
	void surfacesAGuardrailMissingARequiredFieldAsAParseError(@TempDir Path dir) throws Exception {
		// The compact constructor refuses the entry, so the spec on disk never parses
		// rather than parsing a guardrail read as off.
		new AgentSpecWriter().write(SampleAgentSpecs.singleStep(), dir);
		Files.writeString(dir.resolve("manifest.yml"), """
				name: trivial
				version: "0.1.0"
				guardrails:
				  - target: reply
				    concern: secrets
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("PARSE_ERROR")).hasSize(1);
	}

	@Test
	void rejectsAnUnknownNestedKeyInAManifestLevelGuardrail(@TempDir Path dir) throws Exception {
		// The parsed model cannot see a typo'd key — the databind layer dropped it in
		// silence — so the entry is refused as written, the way a misspelled
		// top-level manifest key is.
		new AgentSpecWriter().write(SampleAgentSpecs.singleStep(), dir);
		Files.writeString(dir.resolve("manifest.yml"), """
				name: trivial
				version: "0.1.0"
				guardrails:
				  - kind: deterministic
				    target: reply
				    concern: secrets
				    pattern: "sk-abc123"
				    sevrity: CRITICAL
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("GUARDRAIL_UNKNOWN_KEY");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("sevrity");
		assertThat(issues.get(0).location()).isEqualTo("manifest.yml");
	}

	@Test
	void rejectsAnUnknownNestedKeyInAStepLevelGuardrail(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(SampleAgentSpecs.singleStep(), dir);
		Path stepFile = dir.resolve("steps/say.yml");
		Files.writeString(stepFile, Files.readString(stepFile) + """

				guardrails:
				  - kind: deterministic
				    target: side-effect
				    concern: permissions
				    expression: "rm -rf /"
				    sevvrity: ERROR
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("GUARDRAIL_UNKNOWN_KEY");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("sevvrity");
		assertThat(issues.get(0).location()).isEqualTo("steps/say.yml");
	}

	@Test
	void acceptsAGuardrailCarryingEveryDeclaredKey(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(SampleAgentSpecs.singleStep(), dir);
		Files.writeString(dir.resolve("manifest.yml"), """
				name: trivial
				version: "0.1.0"
				guardrails:
				  - kind: deterministic
				    target: reply
				    concern: secrets
				    pattern: "sk-abc123"
				    prompt: "Check the reply for leaked keys"
				    expression: "total > 100"
				    severity: WARNING
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isTrue();
	}

	@Test
	void rejectsAGoalOutputTypeNothingDeclares() {
		ActionStepSpec step = ActionStepSpec.action("s", "step", List.of(USER_INPUT), BACKGROUND_MESSAGE,
				"Say: {{userInput.content}}");
		GoalStepSpec goal = new GoalStepSpec("goal", "g", "A goal", "NonexistentGoalOutput", true);
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), goal, List.of(step), List.of());

		ValidationResult result = validator.validate(spec);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("DANGLING_TYPE_REF");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("goal output type 'NonexistentGoalOutput'");
	}

	@Test
	void acceptsAGoalStartingInputNoStepProduces() {
		// A declared starting input with no producing step still validates: the run path
		// supplies a class-resolvable declared type from the run's input, and a dynamic
		// declaration like this fixture stays in the YAML for the validator (its run
		// supply
		// is a named residual) — the reachability refusal this check once carried is
		// retired.
		DynamicTypeDef subject = researchSubject();
		ActionStepSpec step = ActionStepSpec.action("s", "step", List.of(USER_INPUT), BACKGROUND_MESSAGE,
				"Say: {{userInput.content}}");
		GoalStepSpec goal = new GoalStepSpec("goal", "performResearch", "A goal", BACKGROUND_MESSAGE, true, null, null,
				List.of("ResearchSubject"));
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), goal, List.of(step), List.of(subject));

		assertThat(validator.validate(spec).isValid()).isTrue();
	}

	@Test
	void acceptsAGoalStartingInputAStepProduces() {
		DynamicTypeDef subject = researchSubject();
		ActionStepSpec extract = ActionStepSpec.action("extractSubject", "step", List.of(USER_INPUT), "ResearchSubject",
				"Extract from {{userInput.content}}");
		GoalStepSpec goal = new GoalStepSpec("goal", "performResearch", "A goal", BACKGROUND_MESSAGE, true, null, null,
				List.of("ResearchSubject"));
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), goal, List.of(extract), List.of(subject));

		assertThat(validator.validate(spec).isValid()).isTrue();
	}

	@Test
	void acceptsAGoalStartingInputTheRunSupplies() {
		GoalStepSpec goal = new GoalStepSpec("goal", "g", "A goal", BACKGROUND_MESSAGE, true, null, null,
				List.of(USER_INPUT));
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), goal, List.of(), List.of());

		assertThat(validator.validate(spec).isValid()).isTrue();
	}

	@Test
	void reportsAnUndeclaredPromptReferenceOnceWhenThePromptRepeatsIt() {
		ActionStepSpec step = ActionStepSpec.action("s", "step", List.of(USER_INPUT), BACKGROUND_MESSAGE,
				"Hello {{someone.name}} and again {{someone.name}}");
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), exportedGoal(), List.of(step), List.of());

		ValidationResult result = validator.validate(spec);

		assertThat(result.issuesWithCode("PROMPT_UNDECLARED_INPUT")).hasSize(1);
	}

	@Test
	void namesThePropertyInAnUndeclaredPromptReference() {
		ActionStepSpec step = ActionStepSpec.action("s", "step", List.of(USER_INPUT), BACKGROUND_MESSAGE,
				"Hello {{someone.name}}");
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), exportedGoal(), List.of(step), List.of());

		ValidationResult result = validator.validate(spec);

		assertThat(result.issuesWithCode("PROMPT_UNDECLARED_INPUT").get(0).message()).contains("{{someone.name}}");
	}

	@Test
	void reportsEmptyStepsWhenStepsHoldsNothingTheFormatCounts(@TempDir Path dir) throws Exception {
		new AgentSpecWriter().write(SampleAgentSpecs.singleStep(), dir);
		Files.delete(dir.resolve("steps/say.yml"));
		Files.createDirectories(dir.resolve("steps/trap.yml"));
		Files.writeString(dir.resolve("steps/notes.txt"), "not a step");

		ValidationResult result = validator.validate(dir);

		assertThat(result.issuesWithCode("LAYOUT_EMPTY_STEPS")).hasSize(1);
	}

	@Test
	void rejectsASpecNameThatIsNotASingleSegment() {
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("../../evil", "1"), exportedGoal(), List.of(), List.of());

		ValidationResult result = validator.validate(spec);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("UNSAFE_NAME")).isNotEmpty();
	}

	@Test
	void rejectsAStepOrTypeNameThatIsNotASingleSegment() {
		ActionStepSpec step = ActionStepSpec.action("../s", "step", List.of(USER_INPUT), BACKGROUND_MESSAGE,
				"Say: {{userInput.content}}");
		DynamicTypeDef type = new DynamicTypeDef("../../T", "t", List.of(), List.of(), true);
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("p", "1"), exportedGoal(), List.of(step), List.of(type));

		ValidationResult result = validator.validate(spec);

		assertThat(result.issuesWithCode("UNSAFE_NAME")).hasSize(2);
	}

	// BH-20: the backing path is checked for existence and shape, and existence alone
	// accepted a path that names something outside the spec. The resolved target has to
	// stay under the spec root, whatever the declared path spells.

	@Test
	void rejectsADocumentReferenceThatTraversesOutOfTheSpec(@TempDir Path root) throws Exception {
		Path spec = root.resolve("spec");
		Path outside = root.resolve("outside");
		Files.createDirectories(outside);
		Files.writeString(outside.resolve("guide.md"), "outside the spec");
		new AgentSpecWriter().write(
				specWithReference(new ReferenceSpec("domain-guide", "document", "../outside/guide.md", null, null)),
				spec);

		ValidationResult result = validator.validate(spec);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("REFERENCE_MISSING_PATH")).isNotEmpty();
	}

	@Test
	void rejectsAPathBackedReferenceThatNamesAnAbsolutePathOutsideTheSpec(@TempDir Path root) throws Exception {
		Path spec = root.resolve("spec");
		Path outside = root.resolve("outside");
		Files.createDirectories(outside);
		Files.writeString(outside.resolve("guide.md"), "outside the spec");
		new AgentSpecWriter().write(specWithReference(
				new ReferenceSpec("domain-guide", "document", outside.resolve("guide.md").toString(), null, null)),
				spec);

		ValidationResult result = validator.validate(spec);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("REFERENCE_MISSING_PATH")).isNotEmpty();
	}

	@Test
	void rejectsASkillsReferenceToADirectoryOutsideTheSpec(@TempDir Path root) throws Exception {
		Path spec = root.resolve("spec");
		Path outside = root.resolve("outside");
		Files.createDirectories(outside.resolve("carried-skills"));
		new AgentSpecWriter().write(
				specWithReference(new ReferenceSpec("carried", "skills", "../outside/carried-skills", null, null)),
				spec);

		ValidationResult result = validator.validate(spec);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("REFERENCE_MISSING_PATH")).isNotEmpty();
	}

	@Test
	void acceptsAPathBackedReferenceCarriedInsideTheSpec(@TempDir Path root) throws Exception {
		Path spec = root.resolve("spec");
		new AgentSpecWriter().write(
				specWithReference(new ReferenceSpec("domain-guide", "document", "references/guide.md", null, null)),
				spec);
		Files.createDirectories(spec.resolve("references"));
		Files.writeString(spec.resolve("references").resolve("guide.md"), "inside the spec");

		assertThat(validator.validate(spec).isValid()).isTrue();
	}

	private static AgentSpec specWithReference(ReferenceSpec reference) {
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "s", "step", List.of(USER_INPUT),
				BACKGROUND_MESSAGE, "Say: {{userInput.content}}", null, null, null, null, null, null, null,
				List.of(reference));
		return new AgentSpec(new AgentSpecManifest("p", "1"), exportedGoal(), List.of(step), List.of());
	}

	private static GoalStepSpec exportedGoal() {
		return new GoalStepSpec("goal", "g", "A goal", BACKGROUND_MESSAGE, true);
	}

	private static AgentSpec specWithAgentGuardrails(GuardrailSpec... rails) {
		ActionStepSpec step = ActionStepSpec.action("s", "step", List.of(USER_INPUT), BACKGROUND_MESSAGE,
				"Say: {{userInput.content}}");
		return new AgentSpec(new AgentSpecManifest("p", "1"), exportedGoal(), null, List.of(step), List.of(), List.of(),
				List.of(rails));
	}

	private static DynamicTypeDef topicBrief() {
		return new DynamicTypeDef(
				"TopicBrief", "brief", List.of(new PropertyDef("topic", "string", "what"),
						new PropertyDef("audience", "string", "who"), new PropertyDef("tone", "string", "how")),
				List.of(), true);
	}

	private static DynamicTypeDef researchSubject() {
		return new DynamicTypeDef("ResearchSubject", "the subject",
				List.of(new PropertyDef("name", "string", "the subject's name")), List.of(), true);
	}

}
