/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import org.iromu.embabel.smith.common.config.ModelEndpointConfig;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.studio.rest.dto.RunRequest;
import org.iromu.embabel.smith.studio.rest.dto.RunResponse;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RunController {

	private final RunFn runner;

	private final ModelEndpointConfig endpoint;

	public RunController(RunFn runner, ModelEndpointConfig endpoint) {
		this.runner = runner;
		this.endpoint = endpoint;
	}

	@PostMapping("/api/run")
	public RunResponse run(@RequestBody RunRequest request) {
		if (request.source() == null || request.source().isBlank()) {
			return RunResponse.error("No source selected; pick a source to run from.");
		}
		String configError = this.endpoint.configError();
		if (configError != null) {
			return RunResponse.noEndpoint(configError);
		}
		TrustTier tier = parseTier(request.trustTier());
		try {
			AgentSpecRunService.RunResult result = this.runner.run(request.source(), request.goal(), request.input(),
					request.planner(), tier, request.model());
			String runId = (result.trace() == null) ? null : result.trace().runId();
			return (result.success()) ? RunResponse.ok(result.output(), runId)
					: RunResponse.failed(result.error(), runId);
		}
		catch (Exception ex) {
			return RunResponse.error("Run failed: " + message(ex));
		}
	}

	private static TrustTier parseTier(String tier) {
		if (tier == null || tier.isBlank()) {
			return TrustTier.STANDARD;
		}
		try {
			return TrustTier.valueOf(tier.trim().toUpperCase());
		}
		catch (IllegalArgumentException ex) {
			return TrustTier.STANDARD;
		}
	}

	private static String message(Exception ex) {
		return (ex.getMessage() == null) ? ex.toString() : ex.getMessage();
	}

	/**
	 * The model-dependent run: source + goal + input + planner + tier + model to a run
	 * result.
	 */
	@FunctionalInterface
	public interface RunFn {

		AgentSpecRunService.RunResult run(String source, String goal, String input, String planner, TrustTier tier,
				String model);

	}

}
