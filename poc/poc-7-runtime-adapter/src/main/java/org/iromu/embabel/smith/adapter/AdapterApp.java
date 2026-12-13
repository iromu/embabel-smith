/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.adapter;

import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.core.AgentPlatform;
import org.iromu.embabel.smith.modelendpoints.ModelEndpointConfig;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * The spec runtime adapter launcher (POC 7).
 *
 * @author Ivan Rodriguez
 */
@SpringBootApplication
public class AdapterApp implements CommandLineRunner {

	private final AgentPlatform platform;

	private final ModelEndpointConfig endpoint;

	private final Path packDir;

	private final String input;

	public AdapterApp(AgentPlatform platform, @Value("${OPENAI_CUSTOM_BASE_URL:}") String baseUrl,
			@Value("${OPENAI_CUSTOM_API_KEY:}") String apiKey, @Value("${OPENAI_CUSTOM_MODELS:}") String models,
			@Value("${EMBABEL_MODELS_DEFAULT_LLM:}") String defaultLlm,
			@Value("${builder.pack-dir:agent-specs/shell-runner}") Path packDir,
			@Value("${builder.input:}") String input) {
		this.platform = platform;
		this.endpoint = new ModelEndpointConfig(baseUrl, apiKey, models, defaultLlm);
		this.packDir = packDir;
		this.input = input;
	}

	public static void main(String[] args) {
		SpringApplication.run(AdapterApp.class, args);
	}

	@Override
	public void run(String... args) {
		String configError = this.endpoint.configError();
		if (configError != null) {
			throw new IllegalStateException(configError);
		}
		if (this.input == null || this.input.isBlank()) {
			throw new IllegalStateException("builder.input is required");
		}

		List<String> available = this.platform.getToolGroupResolver()
			.availableToolGroups()
			.stream()
			.map((m) -> m.getRole())
			.sorted()
			.toList();
		System.out.println("=== Registered tool groups: " + available + " ===");
		if (!available.contains(ShellToolGroup.ROLE)) {
			System.out
				.println("WARNING: the 'shell' tool group is not registered; the spec will run without shell access.");
		}

		System.out.println("=== Running CLI spec over: " + this.input + " ===");
		String result = new AdapterRunner(this.platform).run(this.packDir, this.input);
		System.out.println("=== Spec output ===");
		System.out.println(result);
	}

}
