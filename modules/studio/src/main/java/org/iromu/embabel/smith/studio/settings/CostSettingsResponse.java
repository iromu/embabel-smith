/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.settings;

import org.iromu.embabel.smith.studio.storage.CostSettings;

/**
 * The save-cost-settings response, shaped like {@link StorageSettingsResponse}: on a
 * successful save the stored settings are returned; on a refused save {@code error}
 * carries the reason and nothing is written, so the previous prices remain in effect.
 *
 * @param ok whether the prices were saved.
 * @param settings the saved settings (null when refused).
 * @param error the reason a save was refused.
 * @author Ivan Rodriguez
 */
public record CostSettingsResponse(boolean ok, CostSettings settings, String error) {

	public static CostSettingsResponse of(CostSettings settings) {
		return new CostSettingsResponse(true, settings, null);
	}

	public static CostSettingsResponse failed(String message) {
		return new CostSettingsResponse(false, null, message);
	}
}
