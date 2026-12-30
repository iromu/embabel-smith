/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.util.List;
import java.util.Map;

import com.embabel.agent.api.common.Ai;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

public class SingleShotMultiAgentSpecGenerator implements MultiAgentSpecGenerator {

	/** Classpath location of the bundled multi-agent generation prompt. */
	private static final String PROMPT_RESOURCE = "/prompts/process_to_flow_multi.jinja";

	/** Classpath location of the user message carrying the process description. */
	private static final String USER_PROMPT_RESOURCE = "/prompts/process_to_flow_multi_user.jinja";

	private final SpecPromptCaller caller;

	private final String template;

	private final ObjectMapper json = JsonMapper.builder()
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

	public SingleShotMultiAgentSpecGenerator(Ai ai) {
		this(new AiSpecPromptCaller(ai), defaultPrompt());
	}

	public SingleShotMultiAgentSpecGenerator(Ai ai, String template) {
		this(new AiSpecPromptCaller(ai), template);
	}

	public SingleShotMultiAgentSpecGenerator(SpecPromptCaller caller, String template) {
		this.caller = caller;
		this.template = template;
	}

	/**
	 * The bundled {@code process_to_flow_multi} prompt, which asks for the process JSON.
	 * @return the prompt template text
	 */
	public static String defaultPrompt() {
		return SingleShotAgentSpecGenerator.bundledPrompt(PROMPT_RESOURCE);
	}

	@Override
	public MultiAgentSpecDraft generateMultiAgentSpec(String description) {
		return generateMultiAgentSpec(description, null);
	}

	@Override
	public MultiAgentSpecDraft generateMultiAgentSpec(String description, String model) {
		String user = PromptTemplates.render(USER_PROMPT_RESOURCE, Map.of("document", description));
		String raw = this.caller.call(this.template, user, model);
		MultiAgentSpecResponse response = parse(raw);

		List<AgentSpec> agents = response.agents().stream().map(AgentSpecNormalizer::normalize).toList();
		if (agents.isEmpty()) {
			throw new IllegalStateException("The model decomposed the description into no agents");
		}
		if (agents.size() < 2) {
			// One spec is the other candidate, not a second shape of this one — shipping
			// it as a multi-agent specification would misreport the build.
			throw new IllegalStateException(
					"The model decomposed the description into a single agent, which is not a multi-agent specification");
		}
		String name = (response.process() != null && !response.process().isBlank()) ? response.process()
				: AgentSpecNormalizer.slug(agents.get(0).name());
		return new MultiAgentSpecDraft(name, new MultiAgentSpec(name, agents), List.of());
	}

	private MultiAgentSpecResponse parse(String raw) {
		String extracted = AgentSpecNormalizer.extractJson(raw);
		try {
			MultiAgentSpecResponse response = this.json.readValue(extracted, MultiAgentSpecResponse.class);
			return (response != null) ? response : new MultiAgentSpecResponse(null, List.of());
		}
		catch (Exception ex) {
			throw new IllegalStateException("The model did not return a valid process JSON: " + ex.getMessage(), ex);
		}
	}

	record MultiAgentSpecResponse(String process, List<AgentSpec> agents) {

		MultiAgentSpecResponse {
			agents = (agents != null) ? List.copyOf(agents) : List.of();
		}
	}

}
