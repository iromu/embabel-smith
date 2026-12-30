/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.settings;

import org.iromu.embabel.smith.studio.storage.StorageMigration;

/**
 * The outcome of a migration: the per-table counts on success, the refusal's reason on
 * failure — a failed migration leaves the previous binding in effect.
 */
public record StorageMigrateResponse(boolean ok, String message, String error) {

	public static StorageMigrateResponse of(StorageMigration.MigrationCounts counts) {
		return new StorageMigrateResponse(true,
				"Migrated " + counts.specs() + " agent specifications, " + counts.specFiles() + " skill files, "
						+ counts.multiAgentSpecs() + " multi-agent specifications, " + counts.discoveries()
						+ " discoveries, " + counts.traces() + " traces.",
				null);
	}

	public static StorageMigrateResponse failed(String message) {
		return new StorageMigrateResponse(false, null, message);
	}

}
