/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.signals;

import java.time.Instant;

import org.iromu.embabel.smith.admin.server.observe.SignalKind;

/**
 * One listed run's failure signal on the fleet's surface: the runtime and run it belongs
 * to, the goal it ran, what the classifier read it as, and when it started.
 *
 * @author Ivan Rodriguez
 */
public record SignalView(String runtime, String runId, String goal, SignalKind kind, String detail, String tier,
		Instant at) {

}
