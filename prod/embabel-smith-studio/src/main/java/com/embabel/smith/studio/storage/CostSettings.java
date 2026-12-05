/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.storage;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The studio's cost settings: the price per model step call, in the user's currency,
 * keyed by the model name as the run names it. Persisted as a local JSON document, like
 * the storage settings, and editable at runtime from the Cost pane.
 *
 * <p>
 * A model the user has not priced is simply absent from the map — the UI then shows the
 * run's cost as unknown rather than zero. Keys are stored verbatim, so a price can be
 * entered for a model the endpoint's catalog does not list.
 *
 * @param prices the price per step call by model name, in the order entered.
 * @author Ivan Rodriguez
 */
public record CostSettings(Map<String, Double> prices) {

	public CostSettings {
		prices = (prices != null) ? Collections.unmodifiableMap(new LinkedHashMap<>(prices)) : Map.of();
	}

	/** Nothing configured: no model priced. */
	public static CostSettings defaults() {
		return new CostSettings(Map.of());
	}
}
