/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.embabel.agent.api.validation.guardrails.AssistantMessageGuardRail;
import com.embabel.agent.api.validation.guardrails.GuardRailViolationException;
import com.embabel.agent.core.Blackboard;
import com.embabel.common.core.validation.ValidationError;
import com.embabel.common.core.validation.ValidationResult;
import com.embabel.common.core.validation.ValidationSeverity;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.FormStepSpec;
import org.iromu.embabel.smith.specformat.model.GuardrailSpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Enforces a spec's typed-object guardrails against the run's blackboard after the run.
 * The platform's jakarta validation path is not observable in 1.5.6, so a converted typed
 * object is inspected here off the blackboard: each declared converted OUTPUT binding —
 * the goal's and the steps' output types — is rendered to text and validated against the
 * spec's typed-object rails; an input binding is never inspected. A CRITICAL detection
 * halts the run; advisory severities are logged.
 *
 * @author Ivan Rodriguez
 */
public final class TypedObjectGuardrailChecker {

	private static final Logger log = LoggerFactory.getLogger(TypedObjectGuardrailChecker.class);

	/**
	 * Validates the run's blackboard objects against the spec's typed-object guardrails.
	 * @param spec the agent spec that ran
	 * @param blackboard the run's blackboard, inspected post-conversion
	 * @throws GuardRailViolationException if any guardrail reaches CRITICAL severity
	 */
	public void check(AgentSpec spec, Blackboard blackboard) {
		List<GuardrailSpec> guardrails = typedObjectGuardrailsOf(spec);
		if (guardrails.isEmpty() || (blackboard == null)) {
			return;
		}
		Set<String> outputs = declaredOutputBindings(spec);
		if (outputs.isEmpty()) {
			return;
		}
		validateAll(GuardRailFactory.buildSeamRails(guardrails), blackboard, outputs);
	}

	// Package-private so tests can drive the severity ladder and the union with rails the
	// concern-to-class factory cannot build, e.g. an advisory-severity detection.
	void validateAll(List<AssistantMessageGuardRail> rails, Blackboard blackboard, Set<String> outputBindings) {
		GuardRailViolationException halt = null;
		for (String binding : outputBindings) {
			Object object = blackboard.get(binding);
			if (object == null) {
				continue;
			}
			String rendered = String.valueOf(object);
			if (rendered.isBlank()) {
				continue;
			}
			for (AssistantMessageGuardRail rail : rails) {
				ValidationResult result = rail.validate(rendered, blackboard);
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
					case ERROR -> log.error("Typed-object guardrail '{}' error: {}", guard, violation);
					case WARNING -> log.warn("Typed-object guardrail '{}' warning: {}", guard, violation);
					case INFO -> log.info("Typed-object guardrail '{}' info: {}", guard, violation);
				}
			}
		}
		if (halt != null) {
			throw halt;
		}
	}

	// The run's converted outputs are the bindings the spec declares: the goal's output
	// type and each step's output type, each bound under the decapitalized simple type
	// name the platform derives. Input bindings — the run's input, a step's inputs — are
	// not converted outputs, so they stay unchecked. Package-private so a test can
	// observe the derivation.
	static Set<String> declaredOutputBindings(AgentSpec spec) {
		Set<String> bindings = new LinkedHashSet<>();
		addBinding(bindings, spec.goalOutputType());
		for (ActionStepSpec step : spec.steps()) {
			addBinding(bindings, step.outputTypeName());
		}
		for (FormStepSpec form : spec.formSteps()) {
			addBinding(bindings, form.outputTypeName());
		}
		return bindings;
	}

	private static void addBinding(Set<String> into, String outputTypeName) {
		if ((outputTypeName != null) && !outputTypeName.isBlank()) {
			into.add(variableNameFor(outputTypeName));
		}
	}

	// The variable name the platform derives for a type: the simple name in sentence
	// case, matching SmithGoalSpec's and SmithFormStepSpec's binding names, so the keys
	// checked here are the ones a run binds its converted outputs under.
	private static String variableNameFor(String typeName) {
		String simple = simpleName(typeName);
		if (simple.isEmpty()) {
			return simple;
		}
		if ((simple.length() > 1) && Character.isUpperCase(simple.charAt(0))
				&& Character.isUpperCase(simple.charAt(1))) {
			return simple;
		}
		return Character.toLowerCase(simple.charAt(0)) + simple.substring(1);
	}

	private static String simpleName(String typeName) {
		return typeName.substring(typeName.lastIndexOf('.') + 1);
	}

	// Agent-level guardrails apply to every converted object and the step-level ones are
	// collected beside them, so the blackboard is checked against both. Declaration order
	// is preserved. Model-based rails are skipped: their per-interaction attachment is
	// still pending.
	private static List<GuardrailSpec> typedObjectGuardrailsOf(AgentSpec spec) {
		List<GuardrailSpec> typed = new ArrayList<>();
		addTypedObjectDeterministic(typed, spec.guardrails());
		for (ActionStepSpec step : spec.steps()) {
			addTypedObjectDeterministic(typed, step.guardrails());
		}
		return typed;
	}

	private static void addTypedObjectDeterministic(List<GuardrailSpec> into, List<GuardrailSpec> declared) {
		if (declared == null) {
			return;
		}
		for (GuardrailSpec spec : declared) {
			if (!spec.targetsTypedObject()) {
				continue;
			}
			if (spec.isDeterministic()) {
				into.add(spec);
			}
			else if (spec.isModelBased()) {
				log.warn("Skipping model-based guardrail '{}' at the typed-object seam — enforcement is pending",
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
