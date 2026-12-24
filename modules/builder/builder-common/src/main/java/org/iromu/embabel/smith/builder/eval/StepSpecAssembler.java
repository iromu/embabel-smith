/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.io.IOException;
import java.nio.file.CopyOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.io.Yaml;

public class StepSpecAssembler {

	private static final CopyOption[] COPY = { StandardCopyOption.REPLACE_EXISTING };

	public Path assemble(List<Path> packDirs, Path targetDir) throws IOException {
		return assemble(packDirs, targetDir, null);
	}

	// The model is pinned only in the staged copy: the pack on disk keeps exactly what it
	// had.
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
				Map<String, Object> staged = readStepMap(step);
				boolean referencesNormalized = normalizeReferences(staged);
				if (pinModel || referencesNormalized) {
					if (pinModel) {
						applyModel(staged, model);
					}
					Yaml.mapper().writeValue(target.toFile(), staged);
				}
				else {
					Files.copy(step, target, COPY);
				}
			}
			i++;
		}
		return targetDir;
	}

	private static void applyModel(Map<String, Object> step, String model) {
		Object current = step.get("llm");
		Map<String, Object> llm = new LinkedHashMap<>();
		if (current instanceof Map<?, ?> currentLlm) {
			currentLlm.forEach((key, value) -> llm.put(String.valueOf(key), value));
		}
		llm.put("model", model);
		step.put("llm", llm);
	}

	// Upstream's step model reads references as bare names, so a declaration object is
	// reduced to the name it asks for: the eval deploy constructs nothing from the
	// declarations, and the names must survive the upstream parse.
	private static boolean normalizeReferences(Map<String, Object> step) {
		if (!(step.get("references") instanceof List<?> entries)) {
			return false;
		}
		if (entries.stream().noneMatch((entry) -> entry instanceof Map)) {
			return false;
		}
		List<Object> names = new ArrayList<>();
		for (Object entry : entries) {
			if (entry instanceof Map<?, ?> declaration) {
				Object name = declaration.get("name");
				if ((name != null) && !String.valueOf(name).isBlank()) {
					names.add(String.valueOf(name));
				}
			}
			else if (entry != null) {
				names.add(entry);
			}
		}
		step.put("references", names);
		return true;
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
