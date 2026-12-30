/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.util.ArrayList;
import java.util.List;

import com.embabel.agent.api.validation.guardrails.AssistantMessageGuardRail;
import com.embabel.agent.api.validation.guardrails.GuardRailViolationException;
import com.embabel.agent.core.Blackboard;
import com.embabel.common.core.validation.ValidationError;
import com.embabel.common.core.validation.ValidationResult;
import com.embabel.common.core.validation.ValidationSeverity;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.GuardrailSpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Enforces a spec's reply guardrails against a run's delivered output. The platform's
 * assistant-message seam fires only globally-registered rails, so a YAML-declared reply
 * guardrail never reaches it; Smith validates those here, after the run and before the
 * result is returned. Every applicable rail is evaluated: advisory severities are logged
 * and a CRITICAL halts the run, so the offending output is never delivered.
 *
 * @author Ivan Rodriguez
 */
public final class ReplyGuardrailChecker {

	private static final Logger log = LoggerFactory.getLogger(ReplyGuardrailChecker.class);

	/**
	 * Validates the delivered reply against the spec's reply guardrails.
	 * @param spec the agent spec that ran
	 * @param reply the run's delivered output text
	 * @param blackboard the run's blackboard, used by rails as fact-grounding context
	 * @throws GuardRailViolationException if any guardrail reaches CRITICAL severity
	 */
	public void check(AgentSpec spec, String reply, Blackboard blackboard) {
		List<GuardrailSpec> guardrails = replyGuardrailsOf(spec);
		if (guardrails.isEmpty() || (reply == null) || reply.isBlank()) {
			return;
		}
		validateAll(GuardRailFactory.buildRails(guardrails), reply, blackboard);
	}

	// Package-private so tests can drive the severity ladder and the union with rails the
	// concern-to-class factory cannot build, e.g. an advisory-severity detection.
	void validateAll(List<AssistantMessageGuardRail> rails, String reply, Blackboard blackboard) {
		GuardRailViolationException halt = null;
		for (AssistantMessageGuardRail rail : rails) {
			ValidationResult result = rail.validate(reply, blackboard);
			ValidationSeverity severity = result.getHighestSeverity();
			if (severity == null) {
				continue;
			}
			String guard = rail.getName();
			String violation = joinErrors(result);
			switch (severity) {
				case CRITICAL -> {
					if (halt == null) {
						halt = new GuardRailViolationException(guard, violation, severity);
					}
				}
				case ERROR -> log.error("GuardRail '{}' error: {}", guard, violation);
				case WARNING -> log.warn("GuardRail '{}' warning: {}", guard, violation);
				case INFO -> log.info("GuardRail '{}' info: {}", guard, violation);
			}
		}
		if (halt != null) {
			throw halt;
		}
	}

	// Agent-level guardrails apply to every step's output and the step-level ones are
	// collected beside them, so the delivered result is checked against both. Declaration
	// order is preserved. Model-based rails are skipped: their per-interaction attachment
	// is still pending. Package-private so a test can observe the union's collection.
	static List<GuardrailSpec> replyGuardrailsOf(AgentSpec spec) {
		List<GuardrailSpec> reply = new ArrayList<>();
		addReplyDeterministic(reply, spec.guardrails());
		for (ActionStepSpec step : spec.steps()) {
			addReplyDeterministic(reply, step.guardrails());
		}
		return reply;
	}

	private static void addReplyDeterministic(List<GuardrailSpec> into, List<GuardrailSpec> declared) {
		if (declared == null) {
			return;
		}
		for (GuardrailSpec spec : declared) {
			if (!spec.targetsReply()) {
				continue;
			}
			if (spec.isDeterministic()) {
				into.add(spec);
			}
			else if (spec.isModelBased()) {
				log.warn("Skipping model-based guardrail '{}' at the reply seam — enforcement is pending",
						spec.concern());
			}
		}
	}

	private static String joinErrors(ValidationResult result) {
		return result.getErrors()
			.stream()
			.map(ValidationError::getMessage)
			.reduce((first, second) -> first + "; " + second)
			.orElse("");
	}

}
