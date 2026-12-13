/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.storage;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record CostSettings(Map<String, Double> prices) {

	public CostSettings {
		prices = (prices != null) ? Collections.unmodifiableMap(new LinkedHashMap<>(prices)) : Map.of();
	}

	/** Nothing configured: no model priced. */
	public static CostSettings defaults() {
		return new CostSettings(Map.of());
	}
}
