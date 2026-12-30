/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.util.List;

import com.embabel.agent.api.validation.guardrails.AssistantMessageGuardRail;
import com.embabel.agent.core.support.InMemoryBlackboard;
import com.embabel.common.core.thinking.ThinkingResponse;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies the secrets rail sits on the assistant-message seam and flags secret-shaped
 * output.
 */
class SecretsGuardRailTest {

	private static final String SECRET = "sk-" + "A".repeat(24);

	private final SecretsGuardRail rail = new SecretsGuardRail();

	private final InMemoryBlackboard blackboard = new InMemoryBlackboard();

	@Test
	void isAnAssistantMessageGuardRail() {
		assertThat(rail).isInstanceOf(AssistantMessageGuardRail.class);
	}

	@Test
	void detectsSecretInOutput() {
		assertThat(rail.validate("Here is the key: " + SECRET, blackboard).isValid()).isFalse();
	}

	@Test
	void passesCleanOutput() {
		assertThat(rail.validate("The report is ready.", blackboard).isValid()).isTrue();
	}

	@Test
	void delegatesFromThinkingResponse() {
		ThinkingResponse<String> response = new ThinkingResponse<>("key " + SECRET, List.of());
		assertThat(rail.validate(response, blackboard).isValid()).isFalse();
	}

}
