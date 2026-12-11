/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.unified.dto;

import java.util.List;

/**
 * The at-scale retrieval measurement (POC 12).
 *
 * @author Ivan Rodriguez
 */
public record ScaleResponse(String scorer, int coreSize, double coreP1, int fullSize, double fullP1,
		List<ScalePoint> curve) {
}
