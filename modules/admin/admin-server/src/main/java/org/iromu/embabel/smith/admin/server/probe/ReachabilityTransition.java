/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.probe;

import java.time.Instant;

/**
 * One reachability verdict a probe recorded: when the runtime was seen up or down.
 *
 * @author Ivan Rodriguez
 */
public record ReachabilityTransition(Instant at, boolean reachable) {
}
