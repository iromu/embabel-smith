/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.List;
import java.util.Locale;

import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TrustTierPolicyTest {

	private final TrustTierPolicy policy = new TrustTierPolicy();

	private static AgentSpec spec(String name, String... toolGroups) {
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, name + "Step", "step",
				List.of("com.embabel.agent.domain.io.UserInput"), "com.embabel.agent.spec.model.BackgroundMessage",
				"prompt", null, null, null, null, null, null, List.of(toolGroups));
		return new AgentSpec(new AgentSpecManifest(name, "1.0"), null, List.of(step), List.of());
	}

	@Test
	void shellIsBlockedUnderStandardAndAllowedUnderHigh() {
		AgentSpec shell = spec("shell", "shell");

		List<TrustTierPolicy.Violation> blocked = policy.violations(List.of(shell), TrustTier.STANDARD);
		assertThat(blocked).hasSize(1);
		assertThat(blocked.get(0).specName()).isEqualTo("shell");
		assertThat(blocked.get(0).disallowedGroups()).containsExactly("shell");

		assertThat(policy.violations(List.of(shell), TrustTier.HIGH)).isEmpty();
	}

	@Test
	void aCleanSpecIsAllowedUnderEveryTier() {
		AgentSpec clean = spec("clean");

		assertThat(policy.violations(List.of(clean), TrustTier.STANDARD)).isEmpty();
		assertThat(policy.violations(List.of(clean), TrustTier.HIGH)).isEmpty();
	}

	@Test
	void reportsEveryOffendingSpec() {
		List<TrustTierPolicy.Violation> violations = policy
			.violations(List.of(spec("a", "shell"), spec("clean"), spec("b", "shell")), TrustTier.STANDARD);

		assertThat(violations).extracting(TrustTierPolicy.Violation::specName).containsExactly("a", "b");
	}

	@Test
	void declaredToolGroupsAreTheDistinctGroupsAcrossSteps() {
		AgentSpec spec = spec("p", "shell");
		assertThat(policy.declaredToolGroups(spec)).containsExactly("shell");
	}

	@Test
	void theGrantedTierInABlockMessageIsLowercasedLocaleIndependently() {
		TrustTierPolicy.Violation violation = new TrustTierPolicy.Violation("shell", List.of("shell"));
		Locale original = Locale.getDefault();
		try {
			Locale.setDefault(Locale.forLanguageTag("tr-TR"));

			TrustTierBlockedException blocked = new TrustTierBlockedException(TrustTier.HIGH, List.of(violation));

			assertThat(blocked.getMessage()).contains("granted: high");
		}
		finally {
			Locale.setDefault(original);
		}
	}

}
