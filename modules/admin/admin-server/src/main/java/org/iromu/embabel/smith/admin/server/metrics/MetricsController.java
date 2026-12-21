/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.metrics;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The fleet's telemetry: the sampled event-flow series, the run buckets of the last ten
 * minutes, and the headline tiles.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class MetricsController {

	private final MetricsService metrics;

	public MetricsController(MetricsService metrics) {
		this.metrics = metrics;
	}

	@GetMapping("/api/admin/metrics")
	public MetricsView metrics() {
		return this.metrics.view();
	}

}
