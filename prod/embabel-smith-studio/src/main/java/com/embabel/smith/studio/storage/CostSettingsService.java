/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Persists the cost settings as a local JSON document, the same mechanism and the same
 * directory as {@link StorageSettingsService}: a settings document is read by the studio
 * before it knows whether the database is reachable, so it cannot live in it.
 *
 * <p>
 * Written to {@code <storage-dir>/cost.json} (default {@code ~/.smith/studio}). The
 * directory is overridable (a property in production, a temp dir in tests). Unlike the
 * storage document this one holds no credentials, so no owner-only file mode is applied.
 *
 * @author Ivan Rodriguez
 */
public class CostSettingsService {

	private static final String FILE_NAME = "cost.json";

	private final Path file;

	private final ObjectMapper json = new ObjectMapper().setSerializationInclusion(JsonInclude.Include.NON_NULL)
		.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

	public CostSettingsService(Path directory) {
		this.file = directory.resolve(FILE_NAME);
	}

	/**
	 * The settings document, or {@code null} when no document exists yet.
	 * @return the settings document, or {@code null} when no document exists yet.
	 */
	public CostSettings load() {
		if (!Files.isRegularFile(this.file)) {
			return null;
		}
		try {
			return this.json.readValue(Files.readString(this.file), CostSettings.class);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to read cost settings from " + this.file + ": " + ex.getMessage(),
					ex);
		}
	}

	/**
	 * Writes the settings document, creating the parent directory.
	 * @param settings the settings to persist.
	 */
	public void save(CostSettings settings) {
		try {
			Files.createDirectories(this.file.getParent());
			Files.writeString(this.file, this.json.writeValueAsString(settings));
		}
		catch (IOException ex) {
			throw new UncheckedIOException("Failed to save cost settings to " + this.file, ex);
		}
	}

}
