/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.metrics;

import java.time.Instant;
import java.util.List;

/**
 * The served shape of the fleet's telemetry: the sampled event-flow series, the run
 * buckets of the last ten minutes, and the headline tiles the series feeds.
 *
 * @author Ivan Rodriguez
 */
public record MetricsView(List<MetricSample> samples, List<RunMinute> runs, Tiles tiles, Instant asOf) {

	public record MetricSample(Instant at, int eventsPerMinute, int activeRuns) {
	}

	public record RunMinute(Instant minute, int started, int completed, int failed) {
	}

	public record Tiles(int eventsPerMinute, int activeRuns, int runtimesUp, int runtimesTotal, int failedLastHour) {
	}

}
