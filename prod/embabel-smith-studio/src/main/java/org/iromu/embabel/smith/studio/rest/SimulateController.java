/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import org.iromu.embabel.smith.common.config.ModelEndpointConfig;
import org.iromu.embabel.smith.common.model.AgentSpec;
import org.iromu.embabel.smith.studio.rest.dto.SimulateRequest;
import org.iromu.embabel.smith.studio.rest.dto.SimulateResponse;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SimulateController {

	private final SimulateFn simulator;

	private final ModelEndpointConfig endpoint;

	public SimulateController(SimulateFn simulator, ModelEndpointConfig endpoint) {
		this.simulator = simulator;
		this.endpoint = endpoint;
	}

	@PostMapping("/api/simulate")
	public SimulateResponse simulate(@RequestBody SimulateRequest request) {
		AgentSpec pack = request.pack();
		if (pack == null || pack.goal() == null || pack.goal().name() == null) {
			return SimulateResponse.failed("No pack or goal to simulate; generate a flow first.");
		}
		String configError = this.endpoint.configError();
		if (configError != null) {
			return SimulateResponse.noEndpoint(configError);
		}
		try {
			return this.simulator.simulate(pack, (request.input() == null) ? "" : request.input(), request.model());
		}
		catch (Exception ex) {
			String message = (ex.getMessage() == null) ? ex.toString() : ex.getMessage();
			return SimulateResponse.failed("Simulate failed: " + message);
		}
	}

	/**
	 * The model-dependent dry-run: a pack, a sample input and a model to a run outcome
	 * with its steps.
	 */
	@FunctionalInterface
	public interface SimulateFn {

		SimulateResponse simulate(AgentSpec pack, String input, String model);

	}

}
