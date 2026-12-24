/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.util.List;
import java.util.Map;

import com.embabel.agent.api.common.Ai;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentsPack;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

public class SingleShotAgentsPackGenerator implements AgentsPackGenerator {

	/** Classpath location of the bundled multi-agent generation prompt. */
	private static final String PROMPT_RESOURCE = "/prompts/process_to_flow_multi.jinja";

	/** Classpath location of the user message carrying the process description. */
	private static final String USER_PROMPT_RESOURCE = "/prompts/process_to_flow_multi_user.jinja";

	private final SpecPromptCaller caller;

	private final String template;

	private final ObjectMapper json = JsonMapper.builder()
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

	public SingleShotAgentsPackGenerator(Ai ai) {
		this(new AiSpecPromptCaller(ai), defaultPrompt());
	}

	public SingleShotAgentsPackGenerator(Ai ai, String template) {
		this(new AiSpecPromptCaller(ai), template);
	}

	public SingleShotAgentsPackGenerator(SpecPromptCaller caller, String template) {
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
	public AgentsPackDraft generateAgentsPack(String description) {
		return generateAgentsPack(description, null);
	}

	@Override
	public AgentsPackDraft generateAgentsPack(String description, String model) {
		String user = PromptTemplates.render(USER_PROMPT_RESOURCE, Map.of("document", description));
		String raw = this.caller.call(this.template, user, model);
		MultiPackResponse response = parse(raw);

		List<AgentSpec> agents = response.agents().stream().map(AgentSpecNormalizer::normalize).toList();
		if (agents.isEmpty()) {
			throw new IllegalStateException("The model decomposed the description into no agents");
		}
		if (agents.size() < 2) {
			// One pack is the other candidate, not a second shape of this one — shipping
			// it as an agents-pack would misreport the build.
			throw new IllegalStateException(
					"The model decomposed the description into a single agent, which is not an agents-pack");
		}
		String name = (response.process() != null && !response.process().isBlank()) ? response.process()
				: AgentSpecNormalizer.slug(agents.get(0).name());
		return new AgentsPackDraft(name, new AgentsPack(name, agents), List.of());
	}

	private MultiPackResponse parse(String raw) {
		String packed = AgentSpecNormalizer.extractJson(raw);
		try {
			MultiPackResponse response = this.json.readValue(packed, MultiPackResponse.class);
			return (response != null) ? response : new MultiPackResponse(null, List.of());
		}
		catch (Exception ex) {
			throw new IllegalStateException("The model did not return a valid process JSON: " + ex.getMessage(), ex);
		}
	}

	record MultiPackResponse(String process, List<AgentSpec> agents) {

		MultiPackResponse {
			agents = (agents != null) ? List.copyOf(agents) : List.of();
		}
	}

}
