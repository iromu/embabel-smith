/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import java.util.List;

import org.iromu.embabel.smith.builder.BuildOptions;
import org.iromu.embabel.smith.builder.BuildResult;
import org.iromu.embabel.smith.builder.core.BuildTarget;
import org.iromu.embabel.smith.builder.core.GenerationTechnique;
import org.iromu.embabel.smith.builder.publish.PublishTarget;
import org.iromu.embabel.smith.common.config.ModelEndpointConfig;
import org.iromu.embabel.smith.studio.rest.dto.BuildRequest;
import org.iromu.embabel.smith.studio.rest.dto.BuildResponse;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class BuildController {

	private final BuildFn builder;

	private final ModelEndpointConfig endpoint;

	public BuildController(BuildFn builder, ModelEndpointConfig endpoint) {
		this.builder = builder;
		this.endpoint = endpoint;
	}

	@PostMapping("/api/build")
	public BuildResponse build(@RequestBody BuildRequest request) {
		if (request.description() == null || request.description().isBlank()) {
			return BuildResponse.blocked("input", null, List.of("No description provided; describe the spec to build."),
					"No description provided; describe the spec to build.");
		}
		if (request.outputSource() == null || request.outputSource().isBlank()) {
			return BuildResponse.blocked("input", null,
					List.of("No output source provided; pick where to publish the pack."),
					"No output source provided; pick where to publish the pack.");
		}
		String configError = this.endpoint.configError();
		if (configError != null) {
			return BuildResponse.noEndpoint(configError);
		}
		try {
			PublishTarget target = PublishTarget.parse(request.outputSource());
			BuildOptions options = new BuildOptions(
					(request.maxRefine() == null) ? BuildOptions.DEFAULT_MAX_REFINE : request.maxRefine(),
					BuildOptions.DEFAULT_SCORE_GATE, request.overwrite() != null && request.overwrite(),
					request.push() != null && request.push(), GenerationTechnique.SINGLE_SHOT, BuildTarget.AGENT_SPEC,
					BuildOptions.DEFAULT_MIN_LIFT, request.model());
			return BuildResponse.of(this.builder.build(request.description(), target, options));
		}
		catch (Exception ex) {
			String message = (ex.getMessage() == null) ? ex.toString() : ex.getMessage();
			return BuildResponse.blocked("build", null, List.of(message), message);
		}
	}

	/**
	 * The model-dependent build: description + output source + options to a build result.
	 */
	@FunctionalInterface
	public interface BuildFn {

		BuildResult build(String description, PublishTarget target, BuildOptions options);

	}

}
