/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.observe;

import org.iromu.embabel.smith.admin.server.registry.RegistryService;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * One run's observed flow: the plan's steps and states, the progress counters, and the
 * failure signals. Opening it follows the run over its buffered event stream.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class RunFlowController {

	private final RegistryService registry;

	private final RunObservationService observation;

	public RunFlowController(RegistryService registry, RunObservationService observation) {
		this.registry = registry;
		this.observation = observation;
	}

	@GetMapping("/api/admin/runtimes/{identity}/runs/{runId}/flow")
	public RunFlowView flow(@PathVariable("identity") String identity, @PathVariable("runId") String runId) {
		if (this.registry.find(identity) == null) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
		return this.observation.observe(identity, runId);
	}

}
