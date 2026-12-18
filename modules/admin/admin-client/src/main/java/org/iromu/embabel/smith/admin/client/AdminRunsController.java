/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.client;

import java.util.List;

import org.iromu.embabel.smith.trace.TraceRecord.StepRecord;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * The runtime's listing endpoint: the in-flight and recent runs an admin observer pulls,
 * and the steps one recorded run carries in the trace store.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class AdminRunsController {

	private final RunListingService listingService;

	public AdminRunsController(RunListingService listingService) {
		this.listingService = listingService;
	}

	@GetMapping("/api/admin/runs")
	public List<RunEntry> runs() {
		return this.listingService.listing();
	}

	@GetMapping("/api/admin/runs/{runId}/steps")
	public List<StepRecord> steps(@PathVariable("runId") String runId) {
		return this.listingService.stepsFor(runId);
	}

}
