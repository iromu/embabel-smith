/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.rest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.embabel.smith.builder.improve.TraceWindowReader;
import com.embabel.smith.common.config.ModelEndpointConfig;
import com.embabel.smith.common.trace.TraceRecord;
import com.embabel.smith.studio.rest.dto.TraceInfo;
import com.embabel.smith.studio.storage.StorageContext;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The Traces surface (change 06): the rolling window of a spec's trace records, most
 * recent first, each carrying its per-step records (for step-level drill-down) and the
 * failure reason where present. Offline — reads the selected trace store (JSONL file or
 * database, per the storage settings), no model calls.
 *
 * <p>
 * The {@code model} each trace carries is the model this boot resolves as its default,
 * which is the price key a run is costed at. It is not a captured per-run value: the
 * trace record is written by the runtime's recorder, which applies the run's model
 * override to the steps without naming it in the record, and packs declare no model of
 * their own. So a run that overrode the model is listed here at the default, and a boot
 * with no configured endpoint lists no model at all.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class TraceController {

	private final TraceWindowReader reader;

	private final ModelEndpointConfig endpoint;

	public TraceController(StorageContext storageContext, ModelEndpointConfig endpoint) {
		this.reader = new TraceWindowReader(storageContext.traceStore());
		this.endpoint = endpoint;
	}

	/**
	 * The recent traces for a spec, most recent first, bounded by {@code limit}.
	 * @param spec the spec whose trace window is read.
	 * @param limit the maximum number of recent traces to return.
	 * @return the recent traces, most recent first.
	 */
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

	/**
	 * The model this boot's endpoint would run by default, or {@code null} when it names
	 * none — the price key a trace is costed at.
	 * @return the default model name, or {@code null}.
	 */
	private String defaultModel() {
		if (!this.endpoint.isConfigured()) {
			return null;
		}
		var defaultLlm = this.endpoint.defaultLlm();
		return (defaultLlm == null || defaultLlm.isBlank()) ? null : defaultLlm;
	}

}
