/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.iromu.embabel.smith.builder.improve.TraceWindowReader;
import org.iromu.embabel.smith.common.config.ModelEndpointConfig;
import org.iromu.embabel.smith.common.trace.TraceRecord;
import org.iromu.embabel.smith.studio.rest.dto.TraceInfo;
import org.iromu.embabel.smith.studio.storage.StorageContext;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// A trace names only this boot's default model, not a captured per-run value: a run that overrode the model is still listed at the default.
@RestController
public class TraceController {

	private final TraceWindowReader reader;

	private final ModelEndpointConfig endpoint;

	public TraceController(StorageContext storageContext, ModelEndpointConfig endpoint) {
		this.reader = new TraceWindowReader(storageContext.traceStore());
		this.endpoint = endpoint;
	}

	@GetMapping("/api/traces")
	public List<TraceInfo> traces(@RequestParam("spec") String spec,
			@RequestParam(value = "limit", required = false, defaultValue = "100") int limit) {
		List<TraceRecord> window = this.reader.window(spec);
		int from = Math.max(0, window.size() - Math.max(1, limit));
		List<TraceRecord> recent = new ArrayList<>(window.subList(from, window.size()));
		Collections.reverse(recent); // the window is completion order; the pane wants
										// most recent first
		String model = defaultModel();
		return recent.stream().map((record) -> TraceInfo.of(record, model)).toList();
	}

	private String defaultModel() {
		if (!this.endpoint.isConfigured()) {
			return null;
		}
		var defaultLlm = this.endpoint.defaultLlm();
		return (defaultLlm == null || defaultLlm.isBlank()) ? null : defaultLlm;
	}

}
