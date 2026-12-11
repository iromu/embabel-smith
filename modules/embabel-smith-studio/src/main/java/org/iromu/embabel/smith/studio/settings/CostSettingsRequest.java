/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest.dto;

import java.util.Map;

/**
 * The save-cost-settings request: the whole price table, which replaces the stored one.
 * {@code prices} maps a model name to its price per step call; a model name the catalog
 * does not list is stored as given.
 *
 * @param prices the price per step call by model name, replacing the stored map entirely.
 * @author Ivan Rodriguez
 */
public record CostSettingsRequest(Map<String, Double> prices) {
}
