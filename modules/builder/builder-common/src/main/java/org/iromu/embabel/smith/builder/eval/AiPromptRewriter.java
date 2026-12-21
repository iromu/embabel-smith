/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.util.Map;

import com.embabel.agent.api.common.Ai;
import com.embabel.common.ai.model.LlmOptions;
import org.iromu.embabel.smith.builder.core.AiSpecPromptCaller;
import org.iromu.embabel.smith.builder.core.PromptTemplates;

public class AiPromptRewriter implements PromptRewriter {

	private static final String SYSTEM_PROMPT_RESOURCE = "/prompts/rewrite_action_prompt_system.jinja";

	private static final String USER_PROMPT_RESOURCE = "/prompts/rewrite_action_prompt_user.jinja";

	private final Ai ai;

	private final LlmOptions options;

	public AiPromptRewriter(Ai ai) {
		this(ai, LlmOptions.withDefaults());
	}

	public AiPromptRewriter(Ai ai, LlmOptions options) {
		this.ai = ai;
		this.options = options;
	}

	@Override
	public String rewrite(String currentPrompt, String failureFeedback) {
		return rewrite(currentPrompt, failureFeedback, null);
	}

	@Override
	public String rewrite(String currentPrompt, String failureFeedback, String model) {
		String instruction = PromptTemplates.render(USER_PROMPT_RESOURCE,
				Map.of("eval_failures", failureFeedback, "current_prompt", currentPrompt));
		String content = this.ai.withLlm(AiSpecPromptCaller.pinnedTo(model, this.options))
			.withSystemPrompt(PromptTemplates.render(SYSTEM_PROMPT_RESOURCE))
			.generateText(instruction);
		return (content == null || content.isBlank()) ? currentPrompt : content.trim();
	}

}
