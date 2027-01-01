/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.specdiagram;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.embabel.agent.skills.script.ScriptExecutionResult;
import com.embabel.agent.skills.script.ScriptLanguage;
import com.embabel.agent.skills.script.SkillScript;
import org.iromu.embabel.smith.skill.script.GraalJsSkillScriptExecutionEngine;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import tools.jackson.databind.ObjectMapper;

/**
 * Renders an agent specification as a mermaid graph by running the bundled
 * {@code spec-diagram} skill script through the GraalJS engine — the same engine the
 * runtime attaches skills with, so a diagram drawn here is drawn by the code the product
 * ships.
 *
 * @author Ivan Rodriguez
 */
public class SpecDiagramRenderer {

	private static final ObjectMapper JSON = new ObjectMapper();

	private static final String SCRIPT_RESOURCE = "/skills/spec-diagram/scripts/render-spec-diagram.js";

	private static final long DIAGRAM_TIMEOUT_MILLIS = 10_000L;

	private final GraalJsSkillScriptExecutionEngine engine = new GraalJsSkillScriptExecutionEngine(
			DIAGRAM_TIMEOUT_MILLIS, GraalJsSkillScriptExecutionEngine.DEFAULT_STATEMENT_LIMIT,
			GraalJsSkillScriptExecutionEngine.DEFAULT_MAX_OUTPUT_CHARS,
			GraalJsSkillScriptExecutionEngine.DEFAULT_MAX_SCRIPT_BYTES, Path.of(System.getProperty("java.io.tmpdir")),
			Set.of());

	private Path skillFolder;

	/**
	 * The mermaid block for one specification.
	 * @param spec the specification to draw
	 * @return the rendered {@code flowchart} block, without the surrounding fences
	 * @throws IOException if the script could not be staged or run
	 */
	public String render(AgentSpec spec) throws IOException {
		return run(compact(spec));
	}

	/**
	 * The merged mermaid block of one multi-agent specification.
	 * @param spec the multi-agent-spec to draw
	 * @return the rendered {@code flowchart} block, without the surrounding fences
	 * @throws IOException if the script could not be staged or run
	 */
	public String renderMultiAgent(MultiAgentSpec spec) throws IOException {
		return run(compactMulti(spec));
	}

	private String run(Map<String, Object> json) throws IOException {
		ScriptExecutionResult result = this.engine.execute(script(), List.of(), JSON.writeValueAsString(json),
				List.of());
		if (!(result instanceof ScriptExecutionResult.Success success)) {
			throw new IOException("the spec-diagram script failed: " + result);
		}
		return success.getStdout().strip();
	}

	// The shape the script reads: the names the graph draws and nothing else, so a prompt
	// or a type body never reaches the guest.
	private static Map<String, Object> compact(AgentSpec spec) {
		Map<String, Object> root = new LinkedHashMap<>();
		put(root, "name", spec.name());
		put(root, "version", spec.version());
		if (spec.manifest() != null) {
			put(root, "defaultPlanner", spec.manifest().defaultPlanner());
			put(root, "sampleInput", spec.manifest().sampleInput());
		}
		if (spec.goal() != null) {
			Map<String, Object> goal = new LinkedHashMap<>();
			put(goal, "name", spec.goal().name());
			put(goal, "description", spec.goal().description());
			put(goal, "outputTypeName", spec.goal().outputTypeName());
			put(goal, "export", spec.goal().export());
			root.put("goal", goal);
		}
		List<Object> steps = new ArrayList<>();
		for (var step : spec.steps()) {
			Map<String, Object> entry = new LinkedHashMap<>();
			put(entry, "name", step.name());
			put(entry, "description", step.description());
			entry.put("inputTypeNames", step.inputTypeNames());
			put(entry, "outputTypeName", step.outputTypeName());
			entry.put("references", step.references().stream().map((reference) -> reference.name()).toList());
			entry.put("toolGroups", step.toolGroups());
			steps.add(entry);
		}
		root.put("steps", steps);
		List<Object> types = new ArrayList<>();
		for (var type : spec.types()) {
			Map<String, Object> entry = new LinkedHashMap<>();
			put(entry, "name", type.name());
			put(entry, "description", type.description());
			types.add(entry);
		}
		root.put("types", types);
		return root;
	}

	private static Map<String, Object> compactMulti(MultiAgentSpec spec) {
		Map<String, Object> root = new LinkedHashMap<>();
		put(root, "name", spec.process());
		put(root, "version", spec.version());
		root.put("agents", spec.agents().stream().map(SpecDiagramRenderer::compact).toList());
		return root;
	}

	private static void put(Map<String, Object> target, String key, Object value) {
		if (value != null) {
			target.put(key, value);
		}
	}

	// Staged once per renderer: the engine reads the script from a real path, and a
	// classpath resource inside a compiled image is not one.
	private Path scriptFolder() throws IOException {
		if (this.skillFolder == null) {
			Path folder = Files.createTempDirectory("spec-diagram-skill");
			folder.toFile().deleteOnExit();
			Path script = folder.resolve("scripts").resolve("render-spec-diagram.js");
			Files.createDirectories(script.getParent());
			try (InputStream in = SpecDiagramRenderer.class.getResourceAsStream(SCRIPT_RESOURCE)) {
				if (in == null) {
					throw new IOException("the spec-diagram script is not on the classpath");
				}
				Files.copy(in, script, StandardCopyOption.REPLACE_EXISTING);
			}
			this.skillFolder = folder;
		}
		return this.skillFolder;
	}

	private SkillScript script() throws IOException {
		return new SkillScript("spec-diagram", "render-spec-diagram.js", ScriptLanguage.JAVASCRIPT, scriptFolder());
	}

}
