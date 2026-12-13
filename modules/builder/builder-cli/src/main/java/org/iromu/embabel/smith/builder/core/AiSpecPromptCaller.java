/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import com.embabel.agent.api.common.Ai;
import com.embabel.agent.api.common.PromptRunner;
import com.embabel.agent.api.reference.LlmReference;
import com.embabel.common.ai.model.LlmOptions;

public class AiSpecPromptCaller implements SpecPromptCaller, ReferenceAwarePromptCaller {

	/** The generation answer is a full agent spec, so the budget must not truncate it. */
	private static final int MAX_TOKENS = 12000;

	private final Ai ai;

	private final LlmOptions options;

	public AiSpecPromptCaller(Ai ai) {
		this(ai, LlmOptions.withDefaults().withTemperature(0.2).withMaxTokens(MAX_TOKENS));
	}

	public AiSpecPromptCaller(Ai ai, LlmOptions options) {
		this.ai = ai;
		this.options = options;
	}

	@Override
	public String call(String system, String user) {
		return call(system, user, (String) null);
	}

	@Override
	public String call(String system, String user, String model) {
		return runner(system, model).generateText(user);
	}

	@Override
	public String call(String system, String user, LlmReference reference) {
		return runner(system, null).withReference(reference).generateText(user);
	}

	private PromptRunner runner(String system, String model) {
		PromptRunner runner = this.ai.withLlm(pinnedTo(model, this.options));
		if (system != null && !system.isBlank()) {
			runner = runner.withSystemPrompt(system);
		}
		return runner;
	}

	// The criteria must be cleared or it outranks the model name; a copy because the
	// caller's options are shared across calls.
	public static LlmOptions pinnedTo(String model, LlmOptions base) {
		if (model == null || model.isBlank()) {
			return base;
		}
		LlmOptions pinned = LlmOptions.withDefaults().withDefaultsFrom(base);
		pinned.setModelSelectionCriteria(null);
		pinned.setModel(model);
		return pinned;
	}

}
