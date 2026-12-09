/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.common.io;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.embabel.smith.common.model.ActionStepSpec;
import com.embabel.smith.common.model.AgentSpec;
import com.embabel.smith.common.model.DynamicTypeDef;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Writes a {@link AgentSpec} to disk in the agent spec directory format.
 *
 * <p>
 * Produces {@code manifest.yml}, {@code goal.yml}, the pack's {@code a2ui.yml} when it
 * declares a presentation, one file per action under {@code steps/}, and one file per
 * intermediate type under {@code types/}. An empty {@code types/} directory is still
 * created (with a {@code .gitkeep}) so the layout is complete even for packs with no
 * intermediate types.
 *
 * @author Ivan Rodriguez
 */
public class AgentSpecWriter {

	private final ObjectMapper yaml = Yaml.mapper();

	/**
	 * Writes the pack under {@code dir}, creating directories as needed.
	 * @param pack the agent spec to write
	 * @param dir the directory to write the agent spec under
	 * @return the directory the pack was written to
	 */
	public Path write(AgentSpec pack, Path dir) throws IOException {
		Files.createDirectories(dir);

		writeYaml(dir.resolve("manifest.yml"), pack.manifest());
		writeYaml(dir.resolve("goal.yml"), pack.goal());
		// The writer owns a2ui.yml the way it owns steps/: a rewrite states what the
		// model carries, so a pack that dropped its declaration does not keep the file.
		Path a2uiFile = dir.resolve("a2ui.yml");
		if (pack.presentation() != null) {
			writeYaml(a2uiFile, pack.presentation());
		}
		else {
			Files.deleteIfExists(a2uiFile);
		}

		Path stepsDir = dir.resolve("steps");
		Files.createDirectories(stepsDir);
		clearContents(stepsDir); // drop stale step files from a previous write to this
									// directory
		for (ActionStepSpec step : pack.steps()) {
			writeYaml(stepsDir.resolve(step.name() + ".yml"), step);
		}

		Path typesDir = dir.resolve("types");
		Files.createDirectories(typesDir);
		clearContents(typesDir);
		if (pack.types().isEmpty()) {
			Files.writeString(typesDir.resolve(".gitkeep"), "");
		}
		else {
			for (DynamicTypeDef type : pack.types()) {
				writeYaml(typesDir.resolve(type.name() + ".yml"), type);
			}
		}
		return dir;
	}

	/**
	 * Deletes every regular file in {@code dir} so a re-write is idempotent (no stale
	 * files).
	 * @param dir the directory to clear
	 */
	private void clearContents(Path dir) throws IOException {
		try (var files = Files.list(dir)) {
			for (Path file : files.filter(Files::isRegularFile).toList()) {
				Files.delete(file);
			}
		}
	}

	private void writeYaml(Path file, Object value) throws IOException {
		String content = this.yaml.writeValueAsString(value);
		Files.writeString(file, content, StandardCharsets.UTF_8);
	}

}
