/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.settings;

import org.iromu.embabel.smith.studio.storage.StorageSettings;

public record StorageSettingsResponse(boolean ok, StorageSettings settings, String error) {

	public static StorageSettingsResponse of(StorageSettings settings) {
		return new StorageSettingsResponse(true, settings, null);
	}

	public static StorageSettingsResponse failed(String message) {
		return new StorageSettingsResponse(false, null, message);
	}
}
