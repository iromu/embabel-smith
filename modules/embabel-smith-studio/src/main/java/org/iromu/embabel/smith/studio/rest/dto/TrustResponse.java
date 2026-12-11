/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest.dto;

import java.util.List;

public record TrustResponse(String error, String specName, String tier, boolean allowed, List<String> disallowedGroups,
		List<String> declaredToolGroups) {

	public static TrustResponse ok(String specName, String tier, boolean allowed, List<String> disallowedGroups,
			List<String> declaredToolGroups) {
		return new TrustResponse(null, specName, tier, allowed, disallowedGroups, declaredToolGroups);
	}

	public static TrustResponse error(String error) {
		return new TrustResponse(error, null, null, false, List.of(), List.of());
	}
}
