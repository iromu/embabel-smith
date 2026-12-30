/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.util.List;

import com.embabel.agent.api.validation.guardrails.AssistantMessageGuardRail;
import org.iromu.embabel.smith.specformat.model.GuardrailSpec;

import org.springframework.beans.BeanUtils;

/**
 * Builds guardrail rail class names from {@link GuardrailSpec} declarations.
 *
 * <p>
 * Reply-target deterministic specs map to an {@code AssistantMessageGuardRail} class that
 * the platform's {@code GlobalGuardRailsRegistry} instantiates reflectively (no-arg
 * constructor). Side-effect and typed-object targets are enforced by other seams and are
 * not guardrail rails. Model-based rails need per-interaction attachment, which is
 * pending.
 */
public final class GuardRailFactory {

	private GuardRailFactory() {
		// Utility class
	}

	/**
	 * Builds the guardrail rail class names for reply-target deterministic specs.
	 * @param specs the guardrail specifications
	 * @return fully-qualified class names of the assistant-message rails to build
	 * @throws IllegalArgumentException for model-based rails, non-reply targets, or
	 * unknown kind or concern values
	 */
	public static List<String> buildRailClassNames(List<GuardrailSpec> specs) {
		return specs.stream().map(GuardRailFactory::buildRailClassName).toList();
	}

	/**
	 * Builds the assistant-message rails for reply-target deterministic specs, ready to
	 * validate a delivered reply.
	 * @param specs the guardrail specifications
	 * @return the rails, in declaration order
	 * @throws IllegalArgumentException for model-based rails, non-reply targets, or
	 * unknown kind or concern values
	 */
	public static List<AssistantMessageGuardRail> buildRails(List<GuardrailSpec> specs) {
		return specs.stream().map(GuardRailFactory::buildRail).toList();
	}

	/**
	 * Builds the concern rails for the specs a non-reply seam enforces — side-effect and
	 * typed-object targets. The reply-target refusal {@link #buildRails} applies does not
	 * belong here: those specs name their own seam, and the concern logic behind each
	 * rail is the same whatever string that seam hands it.
	 * @param specs the guardrail specifications for one seam
	 * @return the rails, in declaration order
	 * @throws IllegalArgumentException for model-based rails or unknown kind or concern
	 */
	public static List<AssistantMessageGuardRail> buildSeamRails(List<GuardrailSpec> specs) {
		return specs.stream().map(GuardRailFactory::buildSeamRail).toList();
	}

	private static String buildRailClassName(GuardrailSpec spec) {
		return railClass(spec).getName();
	}

	private static AssistantMessageGuardRail buildRail(GuardrailSpec spec) {
		return BeanUtils.instantiateClass(railClass(spec));
	}

	private static AssistantMessageGuardRail buildSeamRail(GuardrailSpec spec) {
		requireDeterministicKind(spec);
		return BeanUtils.instantiateClass(concernRail(spec.concern()));
	}

	private static Class<? extends AssistantMessageGuardRail> railClass(GuardrailSpec spec) {
		requireDeterministicKind(spec);
		if (!spec.targetsReply()) {
			throw new IllegalArgumentException("Guardrail target '" + spec.target()
					+ "' is not enforced by a guardrail rail: side-effect targets use ToolCallInspector"
					+ " and typed-object targets use the post-conversion seam.");
		}
		return concernRail(spec.concern());
	}

	// The kind refusals are shared: a model-based or unknown-kind spec is refused the
	// same
	// way whichever seam would have enforced it.
	private static void requireDeterministicKind(GuardrailSpec spec) {
		if (spec.isModelBased()) {
			throw new IllegalArgumentException(
					"Model-based guardrails are not yet supported: per-interaction attachment is pending. "
							+ "Use deterministic rails instead.");
		}
		if (!spec.isDeterministic()) {
			throw new IllegalArgumentException(
					"Unknown guardrail kind: " + spec.kind() + ". Expected 'deterministic' or 'model-based'.");
		}
	}

	private static Class<? extends AssistantMessageGuardRail> concernRail(String concern) {
		return switch (concern) {
			case "secrets" -> SecretsGuardRail.class;
			case "policy" -> PolicyGuardRail.class;
			case "hallucination" -> HallucinationGuardRail.class;
			case "permissions" -> PermissionsGuardRail.class;
			case "calculation" -> CalculationGuardRail.class;
			case "other" -> GenericGuardRail.class;
			default -> throw new IllegalArgumentException("Unknown guardrail concern: " + concern
					+ ". Expected one of: secrets, policy, hallucination, permissions, calculation, other.");
		};
	}

}
