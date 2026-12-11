/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import java.util.Map;

import org.iromu.embabel.smith.builder.blueprint.BusinessProcessDiscovery;
import org.iromu.embabel.smith.common.config.ModelEndpointConfig;
import org.iromu.embabel.smith.studio.rest.dto.ExtractRequest;
import org.iromu.embabel.smith.studio.rest.dto.ExtractResponse;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ExtractController {

	private final ExtractFn extractor;

	private final ModelEndpointConfig endpoint;

	private final BusinessProcessDiscovery discovery;

	public ExtractController(ExtractFn extractor, ModelEndpointConfig endpoint, BusinessProcessDiscovery discovery) {
		this.extractor = extractor;
		this.endpoint = endpoint;
		this.discovery = discovery;
	}

	@PostMapping("/api/extract")
	public ExtractResponse extract(@RequestBody ExtractRequest request) {
		String configError = this.endpoint.configError();
		if (configError != null) {
			return ExtractResponse.noEndpoint(configError);
		}
		String corpus;
		try {
			BusinessProcessDiscovery.DiscoverResult result = this.discovery.load(request.path(), request.url());
			corpus = toCorpus(result.docs());
		}
		catch (RuntimeException ex) {
			return ExtractResponse.failed((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
		}
		if (corpus == null || corpus.isBlank()) {
			return ExtractResponse.failed("No documents to extract a process from.");
		}
		try {
			return ExtractResponse.of(this.extractor.extract(corpus, request.model()));
		}
		catch (Exception ex) {
			String message = (ex.getMessage() == null) ? ex.toString() : ex.getMessage();
			return ExtractResponse.failed("Extraction failed: " + message);
		}
	}

	private static String toCorpus(Map<String, String> docs) {
		StringBuilder sb = new StringBuilder();
		docs.forEach((name, body) -> sb.append("--- ").append(name).append(" ---\n").append(body).append("\n\n"));
		return sb.toString().strip();
	}

	/**
	 * The model-dependent extraction: a docs corpus and a model to a business-process
	 * description.
	 */
	@FunctionalInterface
	public interface ExtractFn {

		String extract(String corpus, String model);

	}

}
