/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.improve;

import org.iromu.embabel.smith.modelendpoints.ModelEndpointConfig;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ImproveTextController {

	private final ImproveTextService service;

	private final ModelEndpointConfig endpoint;

	public ImproveTextController(ImproveTextService service, ModelEndpointConfig endpoint) {
		this.service = service;
		this.endpoint = endpoint;
	}

	/**
	 * Revises one prompt, skill document or script with the chosen model. A refusal comes
	 * back as a 200 carrying {@code ok}-less {@code error}, matching the studio's other
	 * model endpoints.
	 */
	@PostMapping("/api/improve/text")
	public ImproveTextResponse improve(@RequestBody ImproveTextRequest request) {
		String configError = this.endpoint.configError();
		if (configError != null) {
			return ImproveTextResponse.noEndpoint(configError);
		}
		if (request.text() == null || request.text().isBlank()) {
			return ImproveTextResponse.failed("There is no text to improve.");
		}
		try {
			return ImproveTextResponse.of(this.service.improve(request.text(), request.kind(), request.model()));
		}
		catch (IllegalArgumentException ex) {
			return ImproveTextResponse.failed(messageOf(ex));
		}
		catch (Exception ex) {
			return ImproveTextResponse.failed("Improvement failed: " + messageOf(ex));
		}
	}

	private static String messageOf(Exception ex) {
		return (ex.getMessage() == null) ? ex.toString() : ex.getMessage();
	}

}
