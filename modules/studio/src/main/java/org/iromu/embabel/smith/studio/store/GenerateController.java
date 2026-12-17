/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.util.Map;

import org.iromu.embabel.smith.builder.blueprint.BlueprintLoader;
import org.iromu.embabel.smith.builder.blueprint.BusinessProcessDiscovery;
import org.iromu.embabel.smith.modelendpoints.ModelEndpointConfig;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class GenerateController {

	private final GenerateFn generator;

	private final ModelEndpointConfig endpoint;

	private final BlueprintLoader loader;

	private final BusinessProcessDiscovery discovery;

	public GenerateController(GenerateFn generator, ModelEndpointConfig endpoint, BlueprintLoader loader,
			BusinessProcessDiscovery discovery) {
		this.generator = generator;
		this.endpoint = endpoint;
		this.loader = loader;
		this.discovery = discovery;
	}

	@PostMapping("/api/generate")
	public GenerateResponse generate(@RequestBody GenerateRequest request) {
		String configError = this.endpoint.configError();
		if (configError != null) {
			return GenerateResponse.noEndpoint(configError);
		}
		String blueprint;
		try {
			blueprint = resolveBlueprint(request);
		}
		catch (RuntimeException ex) {
			return GenerateResponse.failed((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
		}
		if (blueprint == null || blueprint.isBlank()) {
			return GenerateResponse
				.failed("No blueprint: provide a description, a path to business-process docs, or a repository URL.");
		}
		return this.generator.generate(blueprint, request.technique(), request.model());
	}

	/**
	 * The blueprint source: a repository URL is loaded through the same discovery the
	 * discover and extract steps run, so all three sources of this pane resolve the same
	 * way.
	 */
	private String resolveBlueprint(GenerateRequest request) {
		if ((request.url() != null) && !request.url().isBlank()) {
			return toCorpus(this.discovery.load(null, request.url()).docs());
		}
		return this.loader.resolve(request.blueprint(), request.path());
	}

	private static String toCorpus(Map<String, String> docs) {
		StringBuilder sb = new StringBuilder();
		docs.forEach((name, body) -> sb.append("--- ").append(name).append(" ---\n").append(body).append("\n\n"));
		return sb.toString().strip();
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
