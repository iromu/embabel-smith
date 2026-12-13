/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.unified;

import org.iromu.embabel.smith.modelendpoints.ModelEndpointConfig;
import org.iromu.embabel.smith.unified.dto.AuthorDraft;
import org.iromu.embabel.smith.unified.dto.CompileRequest;
import org.iromu.embabel.smith.unified.dto.CompileResponse;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The Author pane (POC 22): compiles a natural-language description into a draft spec.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class AuthorController {

	private final CompileFn compiler;

	private final ModelEndpointConfig endpoint;

	public AuthorController(CompileFn compiler, ModelEndpointConfig endpoint) {
		this.compiler = compiler;
		this.endpoint = endpoint;
	}

	/**
	 * Compile a description into a draft; a clear error when no endpoint is configured.
	 * @param request the compile request (agent name + description).
	 * @return the compile response (draft, or a named error).
	 */
	@PostMapping("/api/compile")
	public CompileResponse compile(@RequestBody CompileRequest request) {
		String description = (request.description() == null) ? "" : request.description();
		if (description.isBlank()) {
			return CompileResponse.badRequest("No description supplied; describe the spec first.");
		}
		String configError = this.endpoint.configError();
		if (configError != null) {
			return CompileResponse.noEndpoint(configError);
		}
		try {
			AuthorDraft draft = this.compiler.compile(request.agentNameOrDefault(), description);
			return CompileResponse.ok(draft);
		}
		catch (Exception ex) {
			return CompileResponse
				.error("Compile failed: " + ((ex.getMessage() == null) ? ex.toString() : ex.getMessage()));
		}
	}

	/**
	 * The model-dependent compile: agent name + description to the mapped
	 * {@link AuthorDraft}.
	 */
	@FunctionalInterface
	public interface CompileFn {

		AuthorDraft compile(String agentName, String description) throws Exception;

	}

}
