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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.io.Yaml;

// Per-spec prefixes keep same-named files from clobbering in the one flat directory the repository reads.
public class StepSpecAssembler {

	private static final CopyOption[] COPY = { StandardCopyOption.REPLACE_EXISTING };

	public Path assemble(List<Path> specDirs, Path targetDir) throws IOException {
		return assemble(specDirs, targetDir, null);
	}

	// The model and the role are properties of the run, not the spec: only the staged
	// copy carries llm.model and llm.role.
	public Path assemble(List<Path> specDirs, Path targetDir, String model) throws IOException {
		return assemble(specDirs, targetDir, model, null);
	}

	public Path assemble(List<Path> specDirs, Path targetDir, String model, String role) throws IOException {
		boolean pinModel = notBlank(model);
		boolean pinRole = notBlank(role);
		Files.createDirectories(targetDir);
		int i = 0;
		for (Path specDir : specDirs) {
			Path goal = specDir.resolve("goal.yml");
			if (!Files.isRegularFile(goal)) {
				throw new IOException("agent spec has no goal.yml: " + specDir);
			}
			stageGoal(goal, targetDir.resolve("goal-" + i + ".yml"));
			for (Path step : yamlFiles(specDir.resolve("steps"))) {
				Path target = targetDir.resolve(i + "-" + step.getFileName().toString());
				Map<String, Object> staged = readStepMap(step);
				// A form step stages under the smith step type whose emit builds the
				// park action onto the hitl layer; nothing else touches it — no model
				// pin, no tools, no references ride a form step.
				if (SmithFormStepSpec.STEP_TYPE.equals(staged.get("stepType"))) {
					staged.put("stepType", SmithFormStepSpec.class.getName());
					Yaml.mapper().writeValue(target.toFile(), staged);
					continue;
				}
				List<String> subagentNames = subagentNamesOf(staged);
				boolean referencesNormalized = normalizeReferences(staged);
				if (pinModel || pinRole || !subagentNames.isEmpty() || referencesNormalized) {
					if (pinModel || pinRole) {
						applyLlmPin(staged, model, role);
					}
					if (!subagentNames.isEmpty()) {
						// The subagent names ride the staged step's tools list: upstream
						// emits only the tools a step names, and subagents is a key the
						// repository's mapper ignores.
						offerSubagentTools(staged, subagentNames);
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

	// A goal carrying an export declaration stages under the smith step type whose emit
	// builds the platform's Export from the declarations; a plain goal copies verbatim.
	private void stageGoal(Path goal, Path target) throws IOException {
		Map<String, Object> staged = readStepMap(goal);
		if (!carriesExportDeclarations(staged)) {
			Files.copy(goal, target, COPY);
			return;
		}
		staged.put("stepType", SmithGoalSpec.class.getName());
		Yaml.mapper().writeValue(target.toFile(), staged);
	}

	private static boolean carriesExportDeclarations(Map<String, Object> goal) {
		return (goal.get("remote") != null) || (goal.get("exportName") != null)
				|| (goal.get("startingInputTypeNames") != null);
	}

	private static void applyLlmPin(Map<String, Object> step, String model, String role) {
		Object current = step.get("llm");
		Map<String, Object> llm = new LinkedHashMap<>();
		if (current instanceof Map<?, ?> currentLlm) {
			currentLlm.forEach((key, value) -> llm.put(String.valueOf(key), value));
		}
		if (notBlank(model)) {
			llm.put("model", model);
		}
		if (notBlank(role)) {
			llm.put("role", role);
		}
		step.put("llm", llm);
	}

	private static List<String> subagentNamesOf(Map<String, Object> step) {
		List<String> names = new ArrayList<>();
		if (step.get("subagents") instanceof List<?> declarations) {
			for (Object declaration : declarations) {
				if (declaration instanceof Map<?, ?> entry) {
					Object name = entry.get("name");
					if ((name != null) && !String.valueOf(name).isBlank()) {
						names.add(String.valueOf(name));
					}
				}
			}
		}
		return names;
	}

	// Upstream's step model reads references as bare names, so a declaration object is
	// reduced to the name it asks for: the runtime constructs the reference from the
	// spec's own model, never from the staged file.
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

	private static void offerSubagentTools(Map<String, Object> step, List<String> names) {
		List<Object> tools = new ArrayList<>();
		if (step.get("tools") instanceof List<?> currentTools) {
			tools.addAll(currentTools);
		}
		for (String name : names) {
			if (!tools.contains(name)) {
				tools.add(name);
			}
		}
		step.put("tools", tools);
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
