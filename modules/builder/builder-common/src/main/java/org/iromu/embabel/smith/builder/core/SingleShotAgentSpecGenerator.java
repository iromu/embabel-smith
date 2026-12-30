/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import com.embabel.agent.api.common.Ai;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

public class SingleShotAgentSpecGenerator implements AgentSpecGenerator {

	/** Classpath location of the bundled generation prompt. */
	private static final String PROMPT_RESOURCE = "/prompts/process_to_flow.jinja";

	/** Classpath location of the user message carrying the process description. */
	private static final String USER_PROMPT_RESOURCE = "/prompts/process_to_flow_user.jinja";

	private final SpecPromptCaller caller;

	private final String template;

	private final ObjectMapper json = JsonMapper.builder()
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

	public SingleShotAgentSpecGenerator(Ai ai) {
		this(new AiSpecPromptCaller(ai), defaultPrompt());
	}

	public SingleShotAgentSpecGenerator(Ai ai, String template) {
		this(new AiSpecPromptCaller(ai), template);
	}

	public SingleShotAgentSpecGenerator(SpecPromptCaller caller, String template) {
		this.caller = caller;
		this.template = template;
	}

	/**
	 * The bundled {@code process_to_flow} prompt, which asks for the agent-spec JSON.
	 * @return the prompt template text.
	 */
	public static String defaultPrompt() {
		return bundledPrompt(PROMPT_RESOURCE);
	}

	static String bundledPrompt(String resource) {
		try (InputStream in = SingleShotAgentSpecGenerator.class.getResourceAsStream(resource)) {
			if (in == null) {
				throw new IllegalStateException("prompt resource not found: " + resource);
			}
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to load prompt " + resource + ": " + ex.getMessage(), ex);
		}
	}

	@Override
	public CompiledDraft generate(String description) {
		return generate(description, null);
	}

	@Override
	public CompiledDraft generate(String description, String model) {
		String user = PromptTemplates.render(USER_PROMPT_RESOURCE, Map.of("document", description));
		String raw = this.caller.call(this.template, user, model);
		AgentSpec spec = parse(raw);
		return new CompiledDraft(spec.name(), spec, List.of());
	}

	private AgentSpec parse(String raw) {
		String extracted = AgentSpecNormalizer.extractJson(raw);
		AgentSpec spec;
		try {
			spec = this.json.readValue(extracted, AgentSpec.class);
		}
		catch (Exception ex) {
			throw new IllegalStateException("The model did not return a valid agent spec JSON: " + ex.getMessage(), ex);
		}
		return AgentSpecNormalizer.normalize(spec);
	}

}
