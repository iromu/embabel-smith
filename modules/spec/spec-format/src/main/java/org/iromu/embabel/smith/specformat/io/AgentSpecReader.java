/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.io;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.FormStepSpec;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.Presentation;
import tools.jackson.databind.ObjectMapper;

/**
 * Reads an agent spec directory into an in-memory {@link AgentSpec}.
 *
 * @author Ivan Rodriguez
 */
public class AgentSpecReader {

	private final ObjectMapper yaml = Yaml.mapper();

	public AgentSpec read(Path dir) throws IOException {
		AgentSpecManifest manifest = readYaml(dir.resolve("manifest.yml"), AgentSpecManifest.class);
		GoalStepSpec goal = readYaml(dir.resolve("goal.yml"), GoalStepSpec.class);
		Presentation presentation = readOptionalYaml(dir.resolve("a2ui.yml"), Presentation.class);

		List<ActionStepSpec> steps = new ArrayList<>();
		List<FormStepSpec> formSteps = new ArrayList<>();
		for (Path file : ymlFiles(dir.resolve("steps"))) {
			// A form step is a smith kind the reader dispatches on, not a file location:
			// both kinds live in steps/, so the stepType decides which model the file is.
			String content = Files.readString(file);
			Map<String, Object> peek = this.yaml.readValue(content, Map.class);
			if ((peek != null) && FormStepSpec.STEP_TYPE.equals(peek.get("stepType"))) {
				formSteps.add(this.yaml.readValue(content, FormStepSpec.class));
			}
			else {
				steps.add(this.yaml.readValue(content, ActionStepSpec.class));
			}
		}

		List<DynamicTypeDef> types = new ArrayList<>();
		for (Path file : ymlFiles(dir.resolve("types"))) {
			types.add(readYaml(file, DynamicTypeDef.class));
		}

		return new AgentSpec(manifest, goal, presentation, steps, formSteps, types,
				(manifest != null) ? manifest.guardrails() : null);
	}

	/**
	 * Reads a spec that ships as a directory on the classpath.
	 * @param resourcePath the slash-separated resource path of the spec directory, e.g.
	 * {@code specs/builder-single-spec}
	 * @return the spec those files declare
	 * @throws IOException when the spec is there but cannot be read
	 * @throws IllegalStateException when nothing is on the classpath at that location
	 */
	public AgentSpec readResource(String resourcePath) throws IOException {
		return read(SpecFolders.classpath(resourcePath));
	}

	private List<Path> ymlFiles(Path dir) throws IOException {
		if (!Files.isDirectory(dir)) {
			return List.of();
		}
		try (Stream<Path> files = Files.list(dir)) {
			return files.filter(Files::isRegularFile)
				.filter(this::isYaml)
				.sorted(Comparator.comparing(Path::toString))
				.toList();
		}
	}

	private boolean isYaml(Path file) {
		String name = file.getFileName().toString();
		return name.endsWith(".yml") || name.endsWith(".yaml");
	}

	private <T> T readYaml(Path file, Class<T> type) throws IOException {
		return this.yaml.readValue(Files.readString(file), type);
	}

	private <T> T readOptionalYaml(Path file, Class<T> type) throws IOException {
		if (!Files.isRegularFile(file)) {
			return null;
		}
		return this.yaml.readValue(Files.readString(file), type);
	}

}
