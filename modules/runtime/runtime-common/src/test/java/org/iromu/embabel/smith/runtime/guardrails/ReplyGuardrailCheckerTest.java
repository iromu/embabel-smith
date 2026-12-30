/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.util.List;

import com.embabel.agent.api.validation.guardrails.GuardRailViolationException;
import com.embabel.agent.core.Blackboard;
import com.embabel.agent.core.support.InMemoryBlackboard;
import com.embabel.common.core.validation.ValidationError;
import com.embabel.common.core.validation.ValidationResult;
import com.embabel.common.core.validation.ValidationSeverity;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.GuardrailSpec;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies the reply-guardrail enforcement path: a spec's reply-target deterministic
 * guardrails are collected as a union across the agent and its steps, built into rails,
 * and validated against a run's delivered output, with a CRITICAL detection halting the
 * run and everything else passing it through.
 */
class ReplyGuardrailCheckerTest {

	private static final String SECRET = "sk-" + "A".repeat(24);

	private static final String SECRET_REPLY = "Here is the key: " + SECRET;

	private static final String BENIGN_REPLY = "The report is ready.";

	private final ReplyGuardrailChecker checker = new ReplyGuardrailChecker();

	private final InMemoryBlackboard blackboard = new InMemoryBlackboard();

	@Test
	void aSecretInTheReplyHaltsTheRun() {
		AgentSpec spec = specWith(List.of(replySecrets()), null);
		assertThatThrownBy(() -> checker.check(spec, SECRET_REPLY, blackboard))
			.isInstanceOf(GuardRailViolationException.class)
			.hasMessageContaining("secrets");
	}

	@Test
	void aBenignReplyIsDeliveredUnhindered() {
		AgentSpec spec = specWith(List.of(replySecrets()), null);
		assertThatCode(() -> checker.check(spec, BENIGN_REPLY, blackboard)).doesNotThrowAnyException();
	}

	@Test
	void aStepLevelSecretsGuardrailFiresOnTheReply() {
		AgentSpec spec = specWith(null, List.of(replySecrets()));
		assertThatThrownBy(() -> checker.check(spec, SECRET_REPLY, blackboard))
			.isInstanceOf(GuardRailViolationException.class);
	}

	@Test
	void agentAndStepGuardrailsComposeAsAUnion() {
		// The agent-level policy rail passes; the step-level secrets rail detects, so the
		// union still halts the run — the step's declaration is enforced beside the
		// agent's.
		AgentSpec spec = specWith(List.of(replyPolicy()), List.of(replySecrets()));
		assertThatThrownBy(() -> checker.check(spec, SECRET_REPLY, blackboard))
			.isInstanceOf(GuardRailViolationException.class);
	}

	@Test
	void aBlankReplyIsNotChecked() {
		AgentSpec spec = specWith(List.of(replySecrets()), null);
		assertThatCode(() -> checker.check(spec, "   ", blackboard)).doesNotThrowAnyException();
	}

	@Test
	void aSideEffectGuardrailIsLeftToItsOwnSeam() {
		// The reply checker enforces reply-target guardrails only; a side-effect
		// declaration belongs to ToolCallInspector, so it never fires against the reply.
		GuardrailSpec sideEffect = new GuardrailSpec("deterministic", "side-effect", "secrets", null, null, null);
		AgentSpec spec = specWith(List.of(sideEffect), null);
		assertThatCode(() -> checker.check(spec, SECRET_REPLY, blackboard)).doesNotThrowAnyException();
	}

	@Test
	void aModelBasedReplyGuardrailIsSkippedNotRejected() {
		// Model-based rails are pending per-interaction attachment; the reply checker
		// filters them out rather than letting the factory reject the run.
		GuardrailSpec modelBased = new GuardrailSpec("model-based", "reply", "policy", null, "Check the policy", null);
		AgentSpec spec = specWith(List.of(modelBased), null);
		assertThatCode(() -> checker.check(spec, SECRET_REPLY, blackboard)).doesNotThrowAnyException();
	}

	@Test
	void anErrorViolationIsLoggedAndTheRunContinues() {
		SeverityRail error = new SeverityRail("policy", ValidationSeverity.ERROR);
		assertThatCode(() -> checker.validateAll(List.of(error), SECRET_REPLY, blackboard)).doesNotThrowAnyException();
	}

	@Test
	void aWarningViolationIsLoggedAndTheRunContinues() {
		SeverityRail warning = new SeverityRail("policy", ValidationSeverity.WARNING);
		assertThatCode(() -> checker.validateAll(List.of(warning), SECRET_REPLY, blackboard))
			.doesNotThrowAnyException();
	}

	@Test
	void aCriticalViolationHaltsTheRun() {
		SeverityRail critical = new SeverityRail("secrets", ValidationSeverity.CRITICAL);
		assertThatThrownBy(() -> checker.validateAll(List.of(critical), SECRET_REPLY, blackboard))
			.isInstanceOf(GuardRailViolationException.class);
	}

	@Test
	void everyApplicableRailIsEvaluatedBeforeTheRunHalts() {
		// The advisory rail declared after the CRITICAL one still runs: composition
		// evaluates
		// the whole union, so a detection is never skipped by short-circuiting on the
		// halt.
		SeverityRail critical = new SeverityRail("secrets", ValidationSeverity.CRITICAL);
		SeverityRail advisory = new SeverityRail("policy", ValidationSeverity.WARNING);
		assertThatThrownBy(() -> checker.validateAll(List.of(critical, advisory), SECRET_REPLY, blackboard))
			.isInstanceOf(GuardRailViolationException.class);
		assertThat(advisory.calls).isEqualTo(1);
	}

	@Test
	void threeGuardrailsOnOneOutputAllFireAndHaltOnTheCritical() {
		SeverityRail first = new SeverityRail("policy", ValidationSeverity.WARNING);
		SeverityRail second = new SeverityRail("hallucination", ValidationSeverity.INFO);
		SeverityRail third = new SeverityRail("secrets", ValidationSeverity.CRITICAL);
		assertThatThrownBy(() -> checker.validateAll(List.of(first, second, third), SECRET_REPLY, blackboard))
			.isInstanceOf(GuardRailViolationException.class);
		assertThat(first.calls).isEqualTo(1);
		assertThat(second.calls).isEqualTo(1);
		assertThat(third.calls).isEqualTo(1);
	}

	private static GuardrailSpec replySecrets() {
		return new GuardrailSpec("deterministic", "reply", "secrets", null, null, null);
	}

	private static GuardrailSpec replyPolicy() {
		return new GuardrailSpec("deterministic", "reply", "policy", null, null, null);
	}

	private static AgentSpec specWith(List<GuardrailSpec> agentLevel, List<GuardrailSpec> stepLevel) {
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "review", "Review the reply", null, null,
				null, null, null, null, null, null, null, null, null, null, null, null, stepLevel);
		return new AgentSpec(new AgentSpecManifest("test-spec", "1.0.0"), null, null, List.of(step), List.of(),
				List.of(), agentLevel);
	}

	// A rail that always detects and reports one fixed severity, so the ladder and the
	// union can be exercised without a shipped concern that produces advisory violations.
	private static final class SeverityRail extends AbstractReplyGuardRail {

		private final String name;

		private final ValidationSeverity severity;

		private int calls;

		private SeverityRail(String name, ValidationSeverity severity) {
			this.name = name;
			this.severity = severity;
		}

		@Override
		public String getName() {
			return this.name;
		}

		@Override
		public String getDescription() {
			return "Test rail emitting a fixed severity";
		}

		@Override
		public ValidationResult validate(String output, Blackboard blackboard) {
			this.calls++;
			return new ValidationResult(false,
					List.of(new ValidationError(this.name, "synthetic violation", this.severity)));
		}

	}

}
