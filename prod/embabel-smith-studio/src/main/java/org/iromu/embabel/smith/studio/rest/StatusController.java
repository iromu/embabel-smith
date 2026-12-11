/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import org.iromu.embabel.smith.common.config.ModelEndpointConfig;
import org.iromu.embabel.smith.studio.rest.dto.StatusResponse;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StatusController {

	private final ModelEndpointConfig endpoint;

	public StatusController(ModelEndpointConfig endpoint) {
		this.endpoint = endpoint;
	}

	@GetMapping("/api/status")
	public StatusResponse status() {
		return new StatusResponse(this.endpoint.isConfigured(),
				(this.endpoint.isConfigured()) ? this.endpoint.defaultLlm() : null, this.endpoint.configError());
	}

}
