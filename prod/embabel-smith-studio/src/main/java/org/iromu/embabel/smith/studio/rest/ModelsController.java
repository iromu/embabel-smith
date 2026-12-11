/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import java.util.Arrays;
import java.util.List;

import com.embabel.common.ai.model.LlmOptions;
import com.embabel.common.ai.model.ModelMetadata;
import com.embabel.common.ai.model.ModelProvider;
import com.embabel.common.ai.model.ModelType;
import org.iromu.embabel.smith.common.config.ModelEndpointConfig;
import org.iromu.embabel.smith.studio.rest.dto.ModelCatalog;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ModelsController {

	private final ModelProvider modelProvider;

	private final ModelEndpointConfig endpoint;

	public ModelsController(ModelProvider modelProvider, ModelEndpointConfig endpoint) {
		this.modelProvider = modelProvider;
		this.endpoint = endpoint;
	}

	@GetMapping("/api/models")
	public ModelCatalog models() {
		return new ModelCatalog(offeredModels(), resolvedDefault());
	}

	private List<String> offeredModels() {
		if (this.endpoint.provider() == ModelEndpointConfig.Provider.OPENAI_CUSTOM
				&& notBlank(this.endpoint.models())) {
			return Arrays.stream(this.endpoint.models().split(","))
				.map(String::trim)
				.filter((s) -> !s.isBlank())
				.distinct()
				.sorted()
				.toList();
		}
		return this.modelProvider.listModels()
			.stream()
			.filter((model) -> model.getType() == ModelType.LLM)
			.map(ModelMetadata::getName)
			.distinct()
			.sorted()
			.toList();
	}

	// The configured default may name a role rather than a model — only the platform can
	// resolve a role.
	private String resolvedDefault() {
		String configured = this.endpoint.defaultLlm();
		if (!notBlank(configured)) {
			return null;
		}
		LlmOptions role = this.modelProvider.configuredOptionsForRole(configured);
		String model = (null != role) ? role.getModel() : null;
		return notBlank(model) ? model : configured;
	}

	private static boolean notBlank(String s) {
		return s != null && !s.isBlank();
	}

}
