/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.unified;

import java.util.List;

import org.iromu.embabel.smith.composer.SpecNode;
import org.iromu.embabel.smith.lifecycle.DriftReport;
import org.iromu.embabel.smith.lifecycle.LifecycleState;
import org.iromu.embabel.smith.lifecycle.SpecEvalTask;
import org.iromu.embabel.smith.modelendpoints.ModelEndpointConfig;
import org.iromu.embabel.smith.unified.dto.CurateRequest;
import org.iromu.embabel.smith.unified.dto.CurateResponse;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The Lifecycle pane (POC 22).
 *
 * @author Ivan Rodriguez
 */
@RestController
public class LifecycleController {

	private final SpecCatalog catalog;

	private final SpecCuration curation;

	private final LiveEvalFn evaluator;

	private final ModelEndpointConfig endpoint;

	public LifecycleController(SpecCatalog catalog, SpecCuration curation, LiveEvalFn evaluator,
			ModelEndpointConfig endpoint) {
		this.catalog = catalog;
		this.curation = curation;
		this.evaluator = evaluator;
		this.endpoint = endpoint;
	}

	/**
	 * Re-evaluate a spec's pass-rate and record its (possibly new) lifecycle state.
	 * @param request the curation request (spec name + tasks).
	 * @return the curation response (before/after state, drift report, or a named error).
	 */
	@PostMapping("/api/curate")
	public CurateResponse curate(@RequestBody CurateRequest request) {
		String specName = (request.specName() == null) ? "" : request.specName();
		if (specName.isBlank()) {
			return CurateResponse.error("No spec selected; pick a spec to re-evaluate first.");
		}
		SpecNode node = this.catalog.get(specName);
		if (node == null) {
			return CurateResponse.error("Unknown spec: " + specName + ". Choose one from the palette.");
		}
		String configError = this.endpoint.configError();
		if (configError != null) {
			return CurateResponse.error(configError);
		}
		try {
			List<SpecEvalTask> tasks = request.tasksOrDefault()
				.stream()
				.map((t) -> new SpecEvalTask(t.input(), t.acceptanceCriteria(),
						(out) -> out != null && !out.isBlank()
								&& out.toLowerCase().contains(t.mustContain().toLowerCase())))
				.toList();
			LifecycleState before = this.curation.stateBefore(specName);
			double measured = this.evaluator.reEval(specName, tasks);
			LifecycleState after = this.curation.curate(specName, measured);
			SpecCuration.Baseline b = this.curation.baseline(specName);
			DriftReport report = new DriftReport(specName, before, after, this.curation.contentDrift(specName),
					b.score(), measured, b.contentHash(), this.curation.currentHash(specName));
			return CurateResponse.from(specName, report, this.curation.surfaced(after));
		}
		catch (Exception ex) {
			return CurateResponse
				.error("Re-eval failed: " + ((ex.getMessage() == null) ? ex.toString() : ex.getMessage()));
		}
	}

	/**
	 * The model-dependent re-eval: spec name + tasks to the measured live eval pass-rate.
	 */
	@FunctionalInterface
	public interface LiveEvalFn {

		double reEval(String specName, List<SpecEvalTask> tasks) throws Exception;

	}

}
