/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.streaming;

import java.util.concurrent.CopyOnWriteArrayList;

import com.embabel.agent.api.common.Ai;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The process-less caller's proof: a build has no process of its own, so it hears the
 * model through its thread's open scope — and the platform runs the LLM call on an
 * Asyncer pool thread, so the scope only arrives if the streaming boot carries it across
 * the hop. Skipped unless {@code OPENAI_CUSTOM_BASE_URL} is set — the model endpoint is
 * fully env-driven.
 */
@SpringBootTest(properties = "embabel-smith.stream-replies=true")
@Tag("live")
@EnabledIfEnvironmentVariable(named = "OPENAI_CUSTOM_BASE_URL", matches = ".+")
class LiveThreadScopeStreamingIT {

	@Autowired
	private TokenDeltaRegistry registry;

	@Autowired
	private Ai ai;

	@Test
	void theCallingThreadsScopeHearsTheTokensAcrossThePlatformsThreadHop() {
		var heard = new CopyOnWriteArrayList<String>();
		String reply;
		try (var scope = this.registry.openThreadScope(heard::add)) {
			reply = this.ai.withLlm("Qwen-instruct").generateText("Reply with exactly: PONG");
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
		assertThat(reply).containsIgnoringCase("PONG");
		// The bug this pins: the call ran to completion on a pool thread while the scope
		// sat
		// on the test thread, so nothing was heard. A non-empty list means the tokens
		// crossed
		// the hop.
		assertThat(heard).isNotEmpty();
		assertThat(String.join("", heard)).containsIgnoringCase("PONG");
	}

}
