/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.unified.dto;

import java.util.List;

/**
 * The result of scanning an agent spec (POC 21).
 *
 * @author Ivan Rodriguez
 */
public record SecurityResponse(String error, String specName, String verdict, String recommendedTier, String summary,
		List<SecurityFinding> findings) {

	public static SecurityResponse error(String error) {
		return new SecurityResponse(error, null, null, null, null, List.of());
	}

	public static SecurityResponse ok(String specName, String verdict, String tier, String summary,
			List<SecurityFinding> findings) {
		return new SecurityResponse(null, specName, verdict, tier, summary, findings);
	}
}
