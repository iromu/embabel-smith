/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.unified.dto;

import java.util.List;

/**
 * The result of a trust-tier check (POC 10).
 *
 * @author Ivan Rodriguez
 */
public record TrustResponse(String error, String specName, String tier, boolean allowed, List<String> disallowedGroups,
		List<String> declaredToolGroups) {

	public static TrustResponse error(String error) {
		return new TrustResponse(error, null, null, false, List.of(), List.of());
	}

	public static TrustResponse ok(String specName, String tier, boolean allowed, List<String> disallowed,
			List<String> declared) {
		return new TrustResponse(null, specName, tier, allowed, disallowed, declared);
	}
}
