/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.embabel.agent.api.validation.guardrails.GuardRailViolationException;
import com.embabel.agent.core.Blackboard;
import com.embabel.agent.core.support.InMemoryBlackboard;
import com.embabel.common.core.validation.ValidationError;
import com.embabel.common.core.validation.ValidationResult;
import com.embabel.common.core.validation.ValidationSeverity;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.FormStepSpec;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.GuardrailSpec;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies the typed-object enforcement path: a spec's typed-object deterministic
 * guardrails are collected as a union across the agent and its steps, built into rails,
 * and validated against the bindings of the run's declared converted outputs only — a
 * secret bound under an input binding is never inspected — with a CRITICAL detection
 * halting the run.
 */
class TypedObjectGuardrailCheckerTest {

	private static final String SECRET = "sk-" + "A".repeat(24);

	private final TypedObjectGuardrailChecker checker = new TypedObjectGuardrailChecker();

	private final InMemoryBlackboard blackboard = new InMemoryBlackboard();

	@Test
	void aSecretInADeclaredConvertedOutputHaltsTheRun() {
		AgentSpec spec = specWith(List.of(typedObjectSecrets()), null);
		blackboard.bind("reportThing", Map.of("apiKey", SECRET));
		assertThatThrownBy(() -> checker.check(spec, blackboard)).isInstanceOf(GuardRailViolationException.class)
			.hasMessageContaining("secrets");
	}

	@Test
	void aSecretInAnUnrelatedInputBindingIsNotChecked() {
		// The spec declares one converted output; the run's input binding carries the
		// same secret-shaped value, and an input is not a converted output, so the
		// rail never inspects it.
		AgentSpec spec = specWith(List.of(typedObjectSecrets()), null);
		blackboard.bind("userInput", Map.of("apiKey", SECRET));
		assertThatCode(() -> checker.check(spec, blackboard)).doesNotThrowAnyException();
	}

	@Test
	void aBenignConvertedObjectIsNotFlagged() {
		AgentSpec spec = specWith(List.of(typedObjectSecrets()), null);
		blackboard.bind("reportThing", Map.of("topic", "weather", "tone", "friendly"));
		assertThatCode(() -> checker.check(spec, blackboard)).doesNotThrowAnyException();
	}

	@Test
	void aStepLevelTypedObjectGuardrailFires() {
		AgentSpec spec = specWith(null, List.of(typedObjectSecrets()));
		blackboard.bind("reportThing", Map.of("apiKey", SECRET));
		assertThatThrownBy(() -> checker.check(spec, blackboard)).isInstanceOf(GuardRailViolationException.class);
	}

	@Test
	void aReplyGuardrailIsLeftToItsOwnSeam() {
		// The typed-object checker enforces typed-object guardrails only; a reply
		// declaration belongs to the assistant-message seam, so it never fires here.
		GuardrailSpec reply = new GuardrailSpec("deterministic", "reply", "secrets", null, null, null);
		AgentSpec spec = specWith(List.of(reply), null);
		blackboard.bind("reportThing", Map.of("apiKey", SECRET));
		assertThatCode(() -> checker.check(spec, blackboard)).doesNotThrowAnyException();
	}

	@Test
	void aSpecWithoutTypedObjectGuardrailsIsNotChecked() {
		AgentSpec spec = specWith(List.of(), null);
		blackboard.bind("reportThing", Map.of("apiKey", SECRET));
		assertThatCode(() -> checker.check(spec, blackboard)).doesNotThrowAnyException();
	}

	@Test
	void declaredOutputsAreDerivedFromTheGoalAndStepOutputTypes() {
		GoalStepSpec goal = new GoalStepSpec(GoalStepSpec.STEP_TYPE, "makeReport", "Make the report", "ReportThing",
				true);
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "review", "Review the report", null,
				"HTTPAudit", null, null, null, null, null, null, null, null, null, null, null, null, null);
		FormStepSpec form = FormStepSpec.form("approveRecord", "Approve the record", "Approve the record",
				"ApprovalRecord");
		AgentSpec spec = new AgentSpec(new AgentSpecManifest("test-spec", "1.0.0"), goal, null, List.of(step),
				List.of(form), List.of(), null);

		// Each declared output type binds under its decapitalized simple name, and an
		// all-uppercase first pair of letters stays as the platform derives it.
		assertThat(TypedObjectGuardrailChecker.declaredOutputBindings(spec)).containsExactly("reportThing", "HTTPAudit",
				"approvalRecord");
	}

	@Test
	void aCriticalViolationHaltsTheRun() {
		SeverityRail critical = new SeverityRail("secrets", ValidationSeverity.CRITICAL);
		blackboard.bind("reportThing", Map.of("topic", "weather"));
		assertThatThrownBy(() -> checker.validateAll(List.of(critical), blackboard, Set.of("reportThing")))
			.isInstanceOf(GuardRailViolationException.class);
	}

	@Test
	void anAdvisoryViolationIsLoggedAndTheRunContinues() {
		SeverityRail advisory = new SeverityRail("policy", ValidationSeverity.WARNING);
		blackboard.bind("reportThing", Map.of("topic", "weather"));
		assertThatCode(() -> checker.validateAll(List.of(advisory), blackboard, Set.of("reportThing")))
			.doesNotThrowAnyException();
	}

	private static GuardrailSpec typedObjectSecrets() {
		return new GuardrailSpec("deterministic", "typed-object", "secrets", null, null, null);
	}

	private static AgentSpec specWith(List<GuardrailSpec> agentLevel, List<GuardrailSpec> stepLevel) {
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "review", "Review the report", null,
				"ReportThing", null, null, null, null, null, null, null, null, null, null, null, null, stepLevel);
		return new AgentSpec(new AgentSpecManifest("test-spec", "1.0.0"), null, null, List.of(step), List.of(),
				List.of(), agentLevel);
	}

	// A rail that always detects and reports one fixed severity, so the ladder can be
	// exercised without a shipped concern that produces advisory violations.
	private static final class SeverityRail extends AbstractReplyGuardRail {

		private final String name;

		private final ValidationSeverity severity;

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
			return new ValidationResult(false,
					List.of(new ValidationError(this.name, "synthetic violation", this.severity)));
		}

	}

}
