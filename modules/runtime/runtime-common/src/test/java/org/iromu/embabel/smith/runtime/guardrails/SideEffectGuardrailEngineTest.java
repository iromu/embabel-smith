/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.util.List;

import com.embabel.agent.skills.script.NoOpExecutionEngine;
import com.embabel.common.core.validation.ValidationSeverity;
import org.iromu.embabel.smith.specformat.model.GuardrailSpec;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies the side-effect guardrail enforcement at the skill-script engine boundary: a
 * spec's side-effect secrets declaration is built into a rail through the seam-aware
 * factory path, and a call that carries a secret is flagged while a benign call passes.
 */
class SideEffectGuardrailEngineTest {

	private static final String SECRET = "sk-" + "A".repeat(24);

	private final SideEffectGuardrailEngine engine = new SideEffectGuardrailEngine(NoOpExecutionEngine.INSTANCE,
			GuardRailFactory.buildSeamRails(List.of(sideEffectSecrets())));

	@Test
	void aSecretInTheArgumentsIsFlaggedAtTheBoundary() {
		var violations = engine.flags(List.of("--key", SECRET), null, List.of(), null);
		assertThat(violations).hasSize(1);
		assertThat(violations.get(0).guard()).isEqualTo("secrets");
		assertThat(violations.get(0).severity()).isEqualTo(ValidationSeverity.CRITICAL);
	}

	@Test
	void aSecretInTheStdinIsFlagged() {
		var violations = engine.flags(List.of(), SECRET, List.of(), null);
		assertThat(violations).hasSize(1);
		assertThat(violations.get(0).guard()).isEqualTo("secrets");
	}

	@Test
	void aBenignCallIsNotFlagged() {
		assertThat(engine.flags(List.of("--count", "5"), null, List.of(), null)).isEmpty();
	}

	@Test
	void anEngineWithNoRailsFlagsNothing() {
		SideEffectGuardrailEngine plain = new SideEffectGuardrailEngine(NoOpExecutionEngine.INSTANCE, List.of());
		assertThat(plain.flags(List.of("--key", SECRET), null, List.of(), null)).isEmpty();
	}

	private static GuardrailSpec sideEffectSecrets() {
		return new GuardrailSpec("deterministic", "side-effect", "secrets", null, null, null);
	}

}
