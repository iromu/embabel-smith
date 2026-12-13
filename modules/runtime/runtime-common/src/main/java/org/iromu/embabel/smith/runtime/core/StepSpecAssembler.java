/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.CopyOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.io.Yaml;

// Per-pack prefixes keep same-named files from clobbering in the one flat directory the repository reads.
public class StepSpecAssembler {

	private static final CopyOption[] COPY = { StandardCopyOption.REPLACE_EXISTING };

	public Path assemble(List<Path> packDirs, Path targetDir) throws IOException {
		return assemble(packDirs, targetDir, null);
	}

	// The model is a property of the run, not the pack: only the staged copy carries
	// llm.model.
	public Path assemble(List<Path> packDirs, Path targetDir, String model) throws IOException {
		boolean pinModel = notBlank(model);
		Files.createDirectories(targetDir);
		int i = 0;
		for (Path packDir : packDirs) {
			Path goal = packDir.resolve("goal.yml");
			if (!Files.isRegularFile(goal)) {
				throw new IOException("agent spec has no goal.yml: " + packDir);
			}
			Files.copy(goal, targetDir.resolve("goal-" + i + ".yml"), COPY);
			for (Path step : yamlFiles(packDir.resolve("steps"))) {
				Path target = targetDir.resolve(i + "-" + step.getFileName().toString());
				if (pinModel) {
					writeWithModel(step, target, model);
				}
				else {
					Files.copy(step, target, COPY);
				}
			}
			i++;
		}
		return targetDir;
	}

	private void writeWithModel(Path source, Path target, String model) throws IOException {
		Map<String, Object> step = readStepMap(source);
		Object current = step.get("llm");
		Map<String, Object> llm = new LinkedHashMap<>();
		if (current instanceof Map<?, ?> currentLlm) {
			currentLlm.forEach((key, value) -> llm.put(String.valueOf(key), value));
		}
		llm.put("model", model);
		step.put("llm", llm);
		Yaml.mapper().writeValue(target.toFile(), step);
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> readStepMap(Path source) throws IOException {
		return Yaml.mapper().readValue(source.toFile(), Map.class);
	}

	private static boolean notBlank(String s) {
		return s != null && !s.isBlank();
	}

	private List<Path> yamlFiles(Path dir) throws IOException {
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

}
