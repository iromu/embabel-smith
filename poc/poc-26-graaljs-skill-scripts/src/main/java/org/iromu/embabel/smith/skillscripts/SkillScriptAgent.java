/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skillscripts;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import com.embabel.agent.api.annotation.AchievesGoal;
import com.embabel.agent.api.annotation.Action;
import com.embabel.agent.api.annotation.Agent;
import com.embabel.agent.api.common.OperationContext;
import com.embabel.agent.domain.io.UserInput;
import com.embabel.agent.skills.Skills;
import com.hubspot.jinjava.Jinjava;
import com.hubspot.jinjava.JinjavaConfig;

/**
 * The end-to-end case: an LLM agent that answers an invoicing question by calling the
 * skill's JavaScript.
 *
 * @author Ivan Rodriguez
 */
@Agent(description = "Answers invoice questions by running the invoice-totalling skill's JavaScript")
public class SkillScriptAgent {

	private static final Jinjava JINJA = new Jinjava(JinjavaConfig.newBuilder()
		.withFailOnUnknownTokens(true)
		.withTrimBlocks(true)
		.withLstripBlocks(true)
		.withKeepTrailingNewline(true)
		.build());

	/**
	 * Prompt that keeps the model on the script instead of doing the arithmetic itself.
	 */
	static final String SYSTEM_PROMPT = render("/prompts/invoicing_assistant.jinja", Map.of());

	private final Skills skills;

	public SkillScriptAgent(Skills skills) {
		this.skills = skills;
	}

	/**
	 * Ask the model, with the skill (and therefore its script) available as tools.
	 * @param request the customer's request, containing the invoice
	 * @param context the operation context supplying the LLM
	 * @return the model's report of the script's output
	 */
	@AchievesGoal(description = "The invoice figures have been computed by the skill's script")
	@Action(description = "Compute invoice figures by calling the skill's JavaScript")
	public ScriptedAnswer totalInvoice(UserInput request, OperationContext context) {
		String answer = context.ai()
			.withDefaultLlm()
			.withReference(this.skills)
			.withSystemPrompt(SYSTEM_PROMPT)
			.generateText(request.getContent());
		return new ScriptedAnswer(answer);
	}

	private static String render(String resource, Map<String, ?> context) {
		try (InputStream in = SkillScriptAgent.class.getResourceAsStream(resource)) {
			if (in == null) {
				throw new IllegalStateException("prompt resource not found: " + resource);
			}
			return JINJA.render(new String(in.readAllBytes(), StandardCharsets.UTF_8), context);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to load prompt " + resource + ": " + ex.getMessage(), ex);
		}
	}

	/**
	 * The answer, produced by the script rather than the model.
	 *
	 * @param content the model's report of the script's figures
	 * @author Ivan Rodriguez
	 */
	public record ScriptedAnswer(String content) {
	}

}
