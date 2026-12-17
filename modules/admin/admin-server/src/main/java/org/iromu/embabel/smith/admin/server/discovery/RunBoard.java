/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.discovery;

import java.time.Instant;
import java.util.List;

import org.iromu.embabel.smith.admin.client.RunEntry;

/**
 * One runtime's runs: the merged listing in the client's entry shape, whether it was
 * pulled, and — when pushed data is in it — the as-of stamp the push carried.
 *
 * @author Ivan Rodriguez
 */
public record RunBoard(String runtime, List<RunEntry> runs, boolean pulled, Instant asOf) {

}
