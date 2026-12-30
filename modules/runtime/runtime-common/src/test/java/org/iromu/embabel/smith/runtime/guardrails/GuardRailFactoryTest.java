/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.GuardrailSpec;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link GuardRailFactory} construction from {@link GuardrailSpec}
 * declarations.
 */
class GuardRailFactoryTest {

	@Test
	void buildsSecretsRailFromReplyDeterministicSpec() {
		GuardrailSpec spec = new GuardrailSpec("deterministic", "reply", "secrets", "sk-[a-zA-Z0-9]{20,}", null, null);
		assertThat(GuardRailFactory.buildRailClassNames(List.of(spec)))
			.containsExactly(SecretsGuardRail.class.getName());
	}

	@Test
	void buildsPolicyRailFromReplyDeterministicSpec() {
		GuardrailSpec spec = new GuardrailSpec("deterministic", "reply", "policy", null, null, null);
		assertThat(GuardRailFactory.buildRailClassNames(List.of(spec)))
			.containsExactly(PolicyGuardRail.class.getName());
	}

	@Test
	void buildsHallucinationRailFromReplyDeterministicSpec() {
		GuardrailSpec spec = new GuardrailSpec("deterministic", "reply", "hallucination", null, null, null);
		assertThat(GuardRailFactory.buildRailClassNames(List.of(spec)))
			.containsExactly(HallucinationGuardRail.class.getName());
	}

	@Test
	void buildsPermissionsRailFromReplyDeterministicSpec() {
		GuardrailSpec spec = new GuardrailSpec("deterministic", "reply", "permissions", null, null, null);
		assertThat(GuardRailFactory.buildRailClassNames(List.of(spec)))
			.containsExactly(PermissionsGuardRail.class.getName());
	}

	@Test
	void buildsCalculationRailFromReplyDeterministicSpec() {
		GuardrailSpec spec = new GuardrailSpec("deterministic", "reply", "calculation", null, null, "amount > 0");
		assertThat(GuardRailFactory.buildRailClassNames(List.of(spec)))
			.containsExactly(CalculationGuardRail.class.getName());
	}

	@Test
	void buildsGenericRailFromReplyDeterministicSpec() {
		GuardrailSpec spec = new GuardrailSpec("deterministic", "reply", "other", null, null, null);
		assertThat(GuardRailFactory.buildRailClassNames(List.of(spec)))
			.containsExactly(GenericGuardRail.class.getName());
	}

	@Test
	void rejectsModelBasedSpec() {
		GuardrailSpec spec = new GuardrailSpec("model-based", "reply", "policy", null,
				"Check if the output violates policy", null);
		assertThatThrownBy(() -> GuardRailFactory.buildRailClassNames(List.of(spec)))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("Model-based guardrails are not yet supported");
	}

	@Test
	void rejectsSideEffectTarget() {
		GuardrailSpec spec = new GuardrailSpec("deterministic", "side-effect", "permissions", null, null, null);
		assertThatThrownBy(() -> GuardRailFactory.buildRailClassNames(List.of(spec)))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("ToolCallInspector");
	}

	@Test
	void rejectsTypedObjectTarget() {
		GuardrailSpec spec = new GuardrailSpec("deterministic", "typed-object", "calculation", null, null,
				"amount > 0");
		assertThatThrownBy(() -> GuardRailFactory.buildRailClassNames(List.of(spec)))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("post-conversion");
	}

	@Test
	void rejectsUnknownKind() {
		GuardrailSpec spec = new GuardrailSpec("unknown", "reply", "secrets", null, null, null);
		assertThatThrownBy(() -> GuardRailFactory.buildRailClassNames(List.of(spec)))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("Unknown guardrail kind");
	}

	@Test
	void rejectsUnknownConcern() {
		GuardrailSpec spec = new GuardrailSpec("deterministic", "reply", "unknown-concern", null, null, null);
		assertThatThrownBy(() -> GuardRailFactory.buildRailClassNames(List.of(spec)))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("Unknown guardrail concern");
	}

	@Test
	void buildsMultipleRailsFromMultipleSpecs() {
		GuardrailSpec spec1 = new GuardrailSpec("deterministic", "reply", "secrets", "sk-[a-zA-Z0-9]{20,}", null, null);
		GuardrailSpec spec2 = new GuardrailSpec("deterministic", "reply", "policy", null, null, null);
		assertThat(GuardRailFactory.buildRailClassNames(List.of(spec1, spec2)))
			.containsExactlyInAnyOrder(SecretsGuardRail.class.getName(), PolicyGuardRail.class.getName());
	}

}
