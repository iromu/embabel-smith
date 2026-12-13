/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.modelendpoints;

import java.util.ArrayList;
import java.util.List;

/**
 * The pluggable, env-driven model endpoint, detected from the environment rather than
 * configured.
 *
 * @author Ivan Rodriguez
 */
public record ModelEndpointConfig(Provider provider, String baseUrl, String apiKey, String models, String defaultLlm) {

	/**
	 * The OpenAI-custom form the POC launchers have always used, so their call sites —
	 * and the env-var names their configuration errors name — are unchanged.
	 */
	public ModelEndpointConfig(String baseUrl, String apiKey, String models, String defaultLlm) {
		this(Provider.OPENAI_CUSTOM, baseUrl, apiKey, models, defaultLlm);
	}

	public static ModelEndpointConfig detect(String customBaseUrl, String customApiKey, String customModels,
			String openAiApiKey, String anthropicApiKey, String defaultLlm) {
		if (notBlank(customBaseUrl) || notBlank(customApiKey) || notBlank(customModels)) {
			return new ModelEndpointConfig(customBaseUrl, customApiKey, customModels, defaultLlm);
		}
		if (notBlank(openAiApiKey)) {
			return new ModelEndpointConfig(Provider.OPENAI, "", openAiApiKey, "", defaultLlm);
		}
		if (notBlank(anthropicApiKey)) {
			return new ModelEndpointConfig(Provider.ANTHROPIC, "", anthropicApiKey, "", defaultLlm);
		}
		return new ModelEndpointConfig(Provider.NONE, "", "", "", defaultLlm);
	}

	public boolean isConfigured() {
		return configError() == null;
	}

	/**
	 * A clear configuration error, or {@code null} when the endpoint is fully configured.
	 */
	public String configError() {
		if (this.provider == Provider.NONE) {
			return "No model endpoint is configured. Set one of "
					+ "OPENAI_CUSTOM_BASE_URL + OPENAI_CUSTOM_API_KEY + OPENAI_CUSTOM_MODELS "
					+ "(any OpenAI-compatible endpoint: LiteLLM, OpenRouter, Ollama), "
					+ "OPENAI_API_KEY (OpenAI), or ANTHROPIC_API_KEY (Anthropic), "
					+ "and EMBABEL_MODELS_DEFAULT_LLM to the model to run.";
		}
		List<String> missing = new ArrayList<>();
		for (String required : this.provider.requiredEnvVars()) {
			if (!isSet(required)) {
				missing.add(required);
			}
		}
		if (missing.isEmpty()) {
			return null;
		}
		return "No resolvable model endpoint is configured. Missing: " + String.join(", ", missing)
				+ ". Set these environment variables to point at " + this.provider.describe() + " before running.";
	}

	private boolean isSet(String envVar) {
		return switch (envVar) {
			case "OPENAI_CUSTOM_BASE_URL" -> notBlank(this.baseUrl);
			case "OPENAI_CUSTOM_API_KEY" -> notBlank(this.apiKey);
			case "OPENAI_CUSTOM_MODELS" -> notBlank(this.models);
			case "OPENAI_API_KEY", "ANTHROPIC_API_KEY" -> notBlank(this.apiKey);
			case "EMBABEL_MODELS_DEFAULT_LLM" -> notBlank(this.defaultLlm);
			default -> true;
		};
	}

	/**
	 * The model providers an endpoint can be detected as, each carrying what it needs to
	 * run.
	 */
	public enum Provider {

		/** An OpenAI-compatible endpoint of any kind, addressed by base URL. */
		OPENAI_CUSTOM("openai-custom",
				List.of("OPENAI_CUSTOM_BASE_URL", "OPENAI_CUSTOM_API_KEY", "OPENAI_CUSTOM_MODELS"),
				"any OpenAI-compatible endpoint (LiteLLM, OpenAI, Ollama, ...)"),

		/** OpenAI itself, whose models Embabel registers from its bundled catalog. */
		OPENAI("openai", List.of("OPENAI_API_KEY", "EMBABEL_MODELS_DEFAULT_LLM"),
				"OpenAI, naming one of its registered models in EMBABEL_MODELS_DEFAULT_LLM"),

		/** Anthropic, whose models Embabel registers from its bundled catalog. */
		ANTHROPIC("anthropic", List.of("ANTHROPIC_API_KEY", "EMBABEL_MODELS_DEFAULT_LLM"),
				"Anthropic, naming one of its registered models in EMBABEL_MODELS_DEFAULT_LLM"),

		/** Nothing in the environment names a provider. */
		NONE("none", List.of(), "no endpoint");

		/** The provider name as reported. */
		private final String id;

		/** The environment variables the provider needs to run. */
		private final List<String> requiredEnvVars;

		/** What the provider talks to, for configuration errors. */
		private final String description;

		Provider(String id, List<String> requiredEnvVars, String description) {
			this.id = id;
			this.requiredEnvVars = requiredEnvVars;
			this.description = description;
		}

		public String id() {
			return this.id;
		}

		public List<String> requiredEnvVars() {
			return this.requiredEnvVars;
		}

		public String describe() {
			return this.description;
		}

	}

	private static boolean notBlank(String s) {
		return s != null && !s.isBlank();
	}
}
