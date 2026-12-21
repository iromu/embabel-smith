/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.improve;

import java.util.Map;
import java.util.Set;

import com.embabel.agent.api.common.Ai;
import com.embabel.common.ai.model.LlmOptions;
import org.iromu.embabel.smith.builder.core.AiSpecPromptCaller;
import org.iromu.embabel.smith.builder.core.PromptTemplates;

/**
 * The on-demand text improver behind the studio's Improve buttons: it takes one prompt,
 * skill document or script and returns a revised version from the chosen model. The
 * {@code kind} picks the revision goal, so a prompt keeps its template variables and a
 * script keeps its interface.
 */
public class ImproveTextService {

	/** The kinds the Improve buttons offer, each with its own revision goal. */
	public static final Set<String> KINDS = Set.of("prompt", "skill", "script");

	private final Ai ai;

	private final LlmOptions options;

	public ImproveTextService(Ai ai) {
		this(ai, LlmOptions.withDefaults());
	}

	public ImproveTextService(Ai ai, LlmOptions options) {
		this.ai = ai;
		this.options = options;
	}

	/**
	 * Revises {@code text} toward the goal of its {@code kind}, on {@code model} (blank
	 * uses the platform default). An empty answer falls back to the input rather than
	 * clearing the editor.
	 */
	public String improve(String text, String kind, String model) {
		if (!KINDS.contains(kind)) {
			throw new IllegalArgumentException("Unknown improve kind '" + kind + "'. Supported: "
					+ String.join(", ", KINDS.stream().sorted().toList()));
		}
		String content = this.ai.withLlm(AiSpecPromptCaller.pinnedTo(model, this.options))
			.withSystemPrompt(PromptTemplates.render("/prompts/improve_" + kind + "_system.jinja"))
			.generateText(
					PromptTemplates.render("/prompts/improve_" + kind + "_user.jinja", Map.of("current_text", text)));
		return (content == null || content.isBlank()) ? text : content.trim();
	}

}
