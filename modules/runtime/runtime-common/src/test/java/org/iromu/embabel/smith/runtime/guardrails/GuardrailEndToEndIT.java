/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.embabel.agent.api.validation.guardrails.GuardRailViolationException;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentProcessStatusCode;
import com.embabel.agent.core.support.InMemoryBlackboard;
import org.iromu.embabel.smith.runtime.TestSpecs;
import org.iromu.embabel.smith.runtime.core.IngestedSource;
import org.iromu.embabel.smith.runtime.core.RunOutcome;
import org.iromu.embabel.smith.runtime.core.RuntimeCore;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.FormStepSpec;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.GuardrailSpec;
import org.iromu.embabel.smith.specformat.model.PropertyDef;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The output-guardrails change end to end: a multi-step spec declaring an agent-level and
 * a step-level guardrail is ingested and run through {@link RuntimeCore}, and the spec's
 * reply union — collected from both scopes — fires and halts on a CRITICAL reply.
 * Offline, every run of the multi-step spec ends at its first model call, so what is
 * under test is that the declarations are carried by the spec, do not hinder the run, and
 * fire on the delivered output. The resume leg drives a form spec whose submission
 * completes without a model call, so the resume path's delivered-output checks run on
 * output the inert endpoint never produced.
 */
@SpringBootTest(properties = { "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=test",
		"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
		// Fail fast on action failures (ActionQos defaults to 5 attempts with backoff).
		"embabel.agent.platform.action-qos.default.max-attempts=1",
		// A dead endpoint fails every invocation, so the 10-attempt data-binding ladder
		// is pure waiting.
		"embabel.agent.platform.llm-operations.data-binding.max-attempts=1" })
class GuardrailEndToEndIT {

	private static final String GOAL = "reportGuarded";

	private static final String GUARDED_FORM_GOAL = "approvalRecorded";

	private static final String SECRET = "sk-" + "A".repeat(24);

	private static final String SECRET_REPLY = "Here is the key: " + SECRET;

	private static final String BENIGN_REPLY = "The report is ready.";

	@TempDir
	Path tmp;

	@Autowired
	private AgentPlatform platform;

	@Test
	void theGuardrailDeclarationsAtBothScopesAreCarriedByTheIngestedSpec() throws IOException {
		IngestedSource ingested = ingest();

		assertThat(ingested.report().lines())
			.as("the spec with its guardrail declarations ingests without a validation refusal")
			.noneMatch((line) -> line.startsWith("agent specification 'guarded-report' failed validation"));

		AgentSpec spec = ingested.specForGoal(GOAL);
		assertThat(spec.guardrails())
			.as("the agent-level guardrails list is carried by the spec read from manifest.yml")
			.isNotEmpty();
		assertThat(spec.steps()).as("and the step-level guardrails list is carried beside it on the step file")
			.anyMatch((step) -> (step.guardrails() != null) && !step.guardrails().isEmpty());
	}

	@Test
	void theRunIsNotHaltedByTheGuardrailDeclarations() throws IOException {
		IngestedSource ingested = ingest();

		RunOutcome outcome = core().run(ingested, GOAL, "carry the task through", null, TrustTier.HIGH);

		assertThat(outcome.error())
			.as("offline the run ends at the model boundary; what the guardrail declarations must not do "
					+ "is halt the run, so the outcome names the goal and is no guardrail refusal")
			.isNotNull()
			.contains(GOAL)
			.doesNotContainIgnoringCase("guardrail")
			.doesNotContainIgnoringCase("guard rail");
	}

	@Test
	void theSpecsReplyUnionHaltsOnACriticalReplyAndDeliversABenignOne() throws IOException {
		IngestedSource ingested = ingest();
		AgentSpec spec = ingested.specForGoal(GOAL);
		ReplyGuardrailChecker checker = new ReplyGuardrailChecker();

		assertThatThrownBy(() -> checker.check(spec, SECRET_REPLY, new InMemoryBlackboard()))
			.as("the reply union — the agent-level secrets rail and the step-level policy rail — is collected "
					+ "from both scopes, and the CRITICAL secrets detection halts the run")
			.isInstanceOf(GuardRailViolationException.class)
			.hasMessageContaining("secrets");

		assertThatCode(() -> checker.check(spec, BENIGN_REPLY, new InMemoryBlackboard()))
			.as("and a benign reply is delivered unhindered, so the rail is not one that blocks everything")
			.doesNotThrowAnyException();
	}

	@Test
	void bothGuardrailScopesAreCollectedIntoTheReplyUnion() throws IOException {
		IngestedSource ingested = ingest();
		AgentSpec spec = ingested.specForGoal(GOAL);

		List<GuardrailSpec> union = ReplyGuardrailChecker.replyGuardrailsOf(spec);

		assertThat(union)
			.as("the reply union collects the agent-level secrets rail and the step-level policy rail, so the "
					+ "step-level declaration is carried into the check instead of being silently dropped")
			.extracting(GuardrailSpec::concern)
			.containsExactly("secrets", "policy");
	}

	@Test
	void aResumedRunWhoseDeliveredOutputCarriesASecretFailsAsAGuardrailOutcome(@TempDir Path tmp) throws Exception {
		RuntimeCore core = core();
		IngestedSource ingested = ingestGuardedFormSpec(core, tmp);

		RunOutcome parked = core.run(ingested, GUARDED_FORM_GOAL, "record the approval", null, TrustTier.STANDARD);
		assertThat(parked.process().getStatus()).isEqualTo(AgentProcessStatusCode.WAITING);

		RunOutcome resumed = core.resume(parked.process().getId(), Map.of("note", SECRET));

		assertThat(resumed.success()).isFalse();
		assertThat(resumed.output()).isNull();
		assertThat(resumed.error())
			.as("the resume path checks the delivered output the way run() does: the agent-level secrets rail "
					+ "fires on the resumed run's delivered JSON")
			.contains("GuardRail 'secrets'");
	}

	@Test
	void aBenignResumeStillDelivers(@TempDir Path tmp) throws Exception {
		RuntimeCore core = core();
		IngestedSource ingested = ingestGuardedFormSpec(core, tmp);

		RunOutcome parked = core.run(ingested, GUARDED_FORM_GOAL, "record the approval", null, TrustTier.STANDARD);

		RunOutcome resumed = core.resume(parked.process().getId(), Map.of("note", BENIGN_REPLY));

		assertThat(resumed.success()).isTrue();
		assertThat(resumed.outputJson().get("note").asString()).isEqualTo(BENIGN_REPLY);
	}

	// The guarded form spec: its form step binds the submission to the declared output,
	// so the resumed run delivers without a model call. One RuntimeCore instance carries
	// the ingest and the resume — the resume path resolves the spec to check against
	// through the core's own ingest record.
	private IngestedSource ingestGuardedFormSpec(RuntimeCore core, Path tmp) throws Exception {
		Path library = tmp.resolve("library");
		new AgentSpecWriter().write(guardedFormSpec(), library.resolve("guardedForm"));

		ResolvedSpecSource resolved = SpecSource.parse("folder:" + library).resolve();
		assertThat(resolved.warnings()).as("the guarded form spec validates").isEmpty();
		return core.ingest(resolved);
	}

	private static AgentSpec guardedFormSpec() {
		GoalStepSpec goal = new GoalStepSpec("goal", GUARDED_FORM_GOAL, "The approval is recorded", "ApprovalRecord",
				true);
		FormStepSpec form = FormStepSpec.form("approveRecord", "Record the approval", "Record the approval",
				"ApprovalRecord");
		DynamicTypeDef type = new DynamicTypeDef("ApprovalRecord", "The approval the operator recorded",
				List.of(new PropertyDef("note", "string", "the operator's note")), List.of(), true);
		GuardrailSpec secrets = new GuardrailSpec("deterministic", "reply", "secrets", null, null, null, "CRITICAL");
		return new AgentSpec(new AgentSpecManifest("guarded-form", "1.0.0"), goal, null, List.of(), List.of(form),
				List.of(type), List.of(secrets));
	}

	private IngestedSource ingest() throws IOException {
		return core().ingest(TestSpecs.resolve(TestSpecs.library(this.tmp, "guarded-report")));
	}

	private RuntimeCore core() {
		return new RuntimeCore(this.platform);
	}

}
