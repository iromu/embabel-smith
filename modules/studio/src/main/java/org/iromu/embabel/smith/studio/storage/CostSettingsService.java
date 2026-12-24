/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

public class CostSettingsService {

	private static final String FILE_NAME = "cost.json";

	private final Path file;

	private final ObjectMapper json = JsonMapper.builder()
		.changeDefaultPropertyInclusion((incl) -> incl.withValueInclusion(JsonInclude.Include.NON_NULL))
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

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
