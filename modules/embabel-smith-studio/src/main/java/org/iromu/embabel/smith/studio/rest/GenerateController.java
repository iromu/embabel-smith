/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import org.iromu.embabel.smith.builder.blueprint.BlueprintLoader;
import org.iromu.embabel.smith.common.config.ModelEndpointConfig;
import org.iromu.embabel.smith.studio.rest.dto.GenerateRequest;
import org.iromu.embabel.smith.studio.rest.dto.GenerateResponse;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class GenerateController {

	private final GenerateFn generator;

	private final ModelEndpointConfig endpoint;

	private final BlueprintLoader loader;

	public GenerateController(GenerateFn generator, ModelEndpointConfig endpoint, BlueprintLoader loader) {
		this.generator = generator;
		this.endpoint = endpoint;
		this.loader = loader;
	}

	@PostMapping("/api/generate")
	public GenerateResponse generate(@RequestBody GenerateRequest request) {
		String configError = this.endpoint.configError();
		if (configError != null) {
			return GenerateResponse.noEndpoint(configError);
		}
		String blueprint;
		try {
			blueprint = this.loader.resolve(request.blueprint(), request.path());
		}
		catch (RuntimeException ex) {
			return GenerateResponse.failed((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
		}
		if (blueprint == null || blueprint.isBlank()) {
			return GenerateResponse.failed("No blueprint: provide a description or a path to business-process docs.");
		}
		return this.generator.generate(blueprint, request.technique(), request.model());
	}

	/**
	 * The model-dependent generation: a blueprint, a generation technique and a model to
	 * a generated pack (plus flow issues).
	 */
	@FunctionalInterface
	public interface GenerateFn {

		GenerateResponse generate(String blueprint, String technique, String model);

	}

}
