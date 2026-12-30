/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.improve;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.GuardrailSpec;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RefinerTest {

	@Test
	void onlyFailingStepPromptChanges() {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2", "s3");
		List<TraceRecord> failures = List
			.of(TestFixtures.failedTrace("r1", "extract", "input", TestFixtures.step("s1", "completed", "ok"),
					TestFixtures.step("s2", "failed", "bad output"), TestFixtures.step("s3", "completed", "ok")));

		Refiner refiner = new Refiner((current, feedback) -> current + " [revised]");
		Refiner.Refinement refinement = refiner.refine(spec, failures);

		assertThat(refinement.changed()).isTrue();
		assertThat(refinement.changedSteps()).containsExactly("s2");
		assertThat(refinement.candidate().step("s2").prompt()).isNotEqualTo(spec.step("s2").prompt());
		assertThat(refinement.candidate().step("s2").prompt()).contains("[revised]");
		// The steps without failure evidence are left unchanged.
		assertThat(refinement.candidate().step("s1").prompt()).isEqualTo(spec.step("s1").prompt());
		assertThat(refinement.candidate().step("s3").prompt()).isEqualTo(spec.step("s3").prompt());
	}

	@Test
	void evidenceIsInRewriteInput() {
		AgentSpec spec = TestFixtures.spec("extract", "s2");
		List<TraceRecord> failures = List.of(TestFixtures.failedTrace("r1", "extract", "the input",
				TestFixtures.step("s2", "failed", "the output excerpt")));

		String[] captured = new String[1];
		Refiner refiner = new Refiner((current, feedback) -> {
			captured[0] = feedback;
			return current + " [revised]";
		});
		refiner.refine(spec, failures);

		assertThat(captured[0]).contains("the input");
		assertThat(captured[0]).contains("the output excerpt");
		assertThat(captured[0]).contains("run failed"); // the failure reason
	}

	@Test
	void noFailureEvidenceLeavesSpecUnchanged() {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		// A failed run with no executed steps (e.g. a model abort) gives no step-level
		// evidence.
		List<TraceRecord> failures = List.of(TestFixtures.failedTrace("r1", "extract", "input"));

		Refiner refiner = new Refiner((current, feedback) -> current + " [revised]");
		Refiner.Refinement refinement = refiner.refine(spec, failures);

		assertThat(refinement.changed()).isFalse();
		assertThat(refinement.changedSteps()).isEmpty();
		assertThat(refinement.candidate()).isSameAs(spec);
	}

	// ---- The candidate's version (change: publish-keeps-versions, task 3.2a) ----

	private static final List<TraceRecord> S2_FAILED = List
		.of(TestFixtures.failedTrace("r1", "extract", "input", TestFixtures.step("s2", "failed", "bad output")));

	/**
	 * The spec under test, at a chosen version and with the optional manifest fields set.
	 */
	private static AgentSpec specAtVersion(String version) {
		AgentSpec base = TestFixtures.spec("extract", "s2");
		return new AgentSpec(new AgentSpecManifest("extract", version, "GOAP", "gpt-4o", "extract the s2 clause"),
				base.goal(), base.steps(), base.types());
	}

	private static Refiner.Refinement refine(AgentSpec spec) {
		return new Refiner((current, feedback) -> current + " [revised]").refine(spec, S2_FAILED);
	}

	@Test
	void candidateIsOnePatchAboveTheSpecItImproves() {
		AgentSpec spec = specAtVersion("1.2.3");

		Refiner.Refinement refinement = refine(spec);

		assertThat(refinement.candidate().version()).isEqualTo("1.2.4");
		// The baseline object is untouched: the loop reads it again as the next pass's
		// baseline.
		assertThat(spec.version()).isEqualTo("1.2.3");
	}

	@Test
	void candidateCarriesTheManifestFieldsTheBumpDidNotChange() {
		AgentSpec spec = specAtVersion("1.2.3");

		AgentSpecManifest candidate = refine(spec).candidate().manifest();

		// The manifest is a record with no withVersion, so a replacement that forgot
		// these
		// would drop them silently rather than fail.
		assertThat(candidate.name()).isEqualTo("extract");
		assertThat(candidate.defaultPlanner()).isEqualTo("GOAP");
		assertThat(candidate.defaultModel()).isEqualTo("gpt-4o");
		assertThat(candidate.sampleInput()).isEqualTo("extract the s2 clause");
	}

	@Test
	void candidateOfASpecDeclaringNoVersionStartsAboveTheStoredDefault() {
		assertThat(refine(specAtVersion(null)).candidate().version()).isEqualTo("1.0.1");
		assertThat(refine(specAtVersion("  ")).candidate().version()).isEqualTo("1.0.1");
	}

	@Test
	void candidateOfANonNumericVersionKeepsTheVersionItDeclares() {
		// Inventing a numeric segment would rewrite a version the artifact states; the
		// outcome is then the store's same-version update, which is the honest answer.
		assertThat(refine(specAtVersion("1.0.0-rc1")).candidate().version()).isEqualTo("1.0.0-rc1");
		assertThat(refine(specAtVersion("v3")).candidate().version()).isEqualTo("v3");
	}

	private static final List<GuardrailSpec> AGENT_GUARDRAILS = List
		.of(new GuardrailSpec("deterministic", "reply", "secrets", "sk-abc123", null, null, "CRITICAL"));

	private static final List<GuardrailSpec> STEP_GUARDRAILS = List
		.of(new GuardrailSpec("model-based", "reply", "policy", null, "Check company policy.", null, "WARNING"));

	@Test
	void guardrailDeclarationsSurviveRefinement() {
		ActionStepSpec guarded = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "s2", "step s2", List.of("UserInput"),
				"BackgroundMessage", "perform s2 carefully {{userInput.content}}", null, null, null, null, null, null,
				null, null, null, null, null, STEP_GUARDRAILS);
		AgentSpec spec = new AgentSpec(
				new AgentSpecManifest("extract", "1.2.3", "GOAP", "gpt-4o", null, AGENT_GUARDRAILS),
				GoalStepSpec.exportedGoal("extract", "goal extract", "BackgroundMessage"), null, List.of(guarded),
				List.of(), List.of(), AGENT_GUARDRAILS);

		Refiner.Refinement refinement = refine(spec);

		assertThat(refinement.changed()).isTrue();
		assertThat(refinement.candidate().version()).isEqualTo("1.2.4");
		// The version bump rebuilds the manifest and the spec around it; the
		// agent-level list lives on both and neither may lose it.
		assertThat(refinement.candidate().guardrails()).isEqualTo(AGENT_GUARDRAILS);
		assertThat(refinement.candidate().manifest().guardrails()).isEqualTo(AGENT_GUARDRAILS);
		// The prompt rewrite rebuilds the failing step, guardrails included.
		assertThat(refinement.candidate().step("s2").prompt()).contains("[revised]");
		assertThat(refinement.candidate().step("s2").guardrails()).isEqualTo(STEP_GUARDRAILS);
	}

}
