/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.io;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.FormStepSpec;
import tools.jackson.databind.ObjectMapper;

/**
 * Writes a {@link AgentSpec} to disk in the agent spec directory format.
 *
 * @author Ivan Rodriguez
 */
public class AgentSpecWriter {

	private final ObjectMapper yaml = Yaml.mapper();

	/**
	 * Writes the spec under {@code dir}, creating directories as needed.
	 * @param spec the agent spec to write
	 * @param dir the directory to write the agent spec under
	 * @return the directory the spec was written to
	 */
	public Path write(AgentSpec spec, Path dir) throws IOException {
		Files.createDirectories(dir);

		// AgentSpec.guardrails is the canonical agent-level list; the written manifest
		// carries it.
		AgentSpecManifest manifest = spec.manifest();
		AgentSpecManifest manifestToWrite = (manifest != null)
				? new AgentSpecManifest(manifest.name(), manifest.version(), manifest.defaultPlanner(),
						manifest.defaultModel(), manifest.sampleInput(), spec.guardrails())
				: null;
		writeYaml(dir.resolve("manifest.yml"), manifestToWrite);
		writeYaml(dir.resolve("goal.yml"), spec.goal());
		// The writer owns a2ui.yml the way it owns steps/: a rewrite states what the
		// model carries, so a spec that dropped its declaration does not keep the file.
		Path a2uiFile = dir.resolve("a2ui.yml");
		if (spec.presentation() != null) {
			writeYaml(a2uiFile, spec.presentation());
		}
		else {
			Files.deleteIfExists(a2uiFile);
		}

		Path stepsDir = dir.resolve("steps");
		Files.createDirectories(stepsDir);
		clearContents(stepsDir); // drop stale step files from a previous write to this
									// directory
		for (ActionStepSpec step : spec.steps()) {
			writeYaml(SpecPaths.resolveUnder(stepsDir, step.name() + ".yml"), step);
		}
		for (FormStepSpec step : spec.formSteps()) {
			writeYaml(SpecPaths.resolveUnder(stepsDir, step.name() + ".yml"), step);
		}

		Path typesDir = dir.resolve("types");
		Files.createDirectories(typesDir);
		clearContents(typesDir);
		if (spec.types().isEmpty()) {
			Files.writeString(typesDir.resolve(".gitkeep"), "");
		}
		else {
			for (DynamicTypeDef type : spec.types()) {
				writeYaml(SpecPaths.resolveUnder(typesDir, type.name() + ".yml"), type);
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
