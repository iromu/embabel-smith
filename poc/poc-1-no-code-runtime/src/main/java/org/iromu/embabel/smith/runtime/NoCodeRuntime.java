/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime;

import java.nio.file.Path;

import com.embabel.agent.core.AgentPlatform;
import org.iromu.embabel.smith.modelendpoints.ModelEndpointConfig;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * The fixed no-code runtime launcher (POC 1).
 *
 * @author Ivan Rodriguez
 */
@SpringBootApplication
public class NoCodeRuntime implements CommandLineRunner {

	private final AgentPlatform platform;

	private final ModelEndpointConfig endpoint;

	private final Path packDir;

	private final String input;

	private final String plannerOverride;

	public NoCodeRuntime(AgentPlatform platform, @Value("${OPENAI_CUSTOM_BASE_URL:}") String baseUrl,
			@Value("${OPENAI_CUSTOM_API_KEY:}") String apiKey, @Value("${OPENAI_CUSTOM_MODELS:}") String models,
			@Value("${EMBABEL_MODELS_DEFAULT_LLM:}") String defaultLlm,
			@Value("${builder.pack-dir:agent-specs/explainer}") Path packDir, @Value("${builder.input:}") String input,
			@Value("${builder.planner:}") String plannerOverride) {
		this.platform = platform;
		this.endpoint = new ModelEndpointConfig(baseUrl, apiKey, models, defaultLlm);
		this.packDir = packDir;
		this.input = input;
		this.plannerOverride = plannerOverride;
	}

	public static void main(String[] args) {
		SpringApplication.run(NoCodeRuntime.class, args);
	}

	@Override
	public void run(String... args) {
		String configError = this.endpoint.configError();
		if (configError != null) {
			throw new IllegalStateException(configError);
		}

		String result = new SpecRunner(this.platform).run(this.packDir, this.input, this.plannerOverride);
		System.out.println("=== Spec output ===");
		System.out.println(result);
	}

}
