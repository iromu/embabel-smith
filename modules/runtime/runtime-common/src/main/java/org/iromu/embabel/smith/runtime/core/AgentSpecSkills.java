/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import com.embabel.agent.api.reference.LlmReference;
import com.embabel.agent.skills.Skills;
import com.embabel.agent.skills.script.NoOpExecutionEngine;
import com.embabel.agent.skills.script.ProcessSkillScriptExecutionEngine;
import com.embabel.agent.skills.script.ScriptExecutionResult;
import com.embabel.agent.skills.script.ScriptLanguage;
import com.embabel.agent.skills.script.SkillScript;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import com.embabel.agent.skills.support.LoadedSkill;
import com.embabel.agent.skills.support.ResourceType;

// Skills come from the definition's own skills/ and its parent's only — a higher ancestor can double as source root.
public final class AgentSpecSkills {

	/** The reference name a folder's shared {@code skills/} directory contributes. */
	public static final String SHARED_REFERENCE_NAME = "shared-skills";

	/** The switch that decides whether a skill's scripts run, off unless set. */
	public static final String SCRIPT_ENGINE_PROPERTY = "embabel-smith.tools.scripts.engine";

	private final List<LlmReference> references;

	private final Map<String, LlmReference> carried;

	private final Map<String, LlmReference> scriptFree;

	private final List<String> notes;

	private AgentSpecSkills(List<LlmReference> references, Map<String, LlmReference> carried,
			Map<String, LlmReference> scriptFree, List<String> notes) {
		this.references = List.copyOf(references);
		this.carried = Map.copyOf(carried);
		this.scriptFree = Map.copyOf(scriptFree);
		this.notes = List.copyOf(notes);
	}

	public static AgentSpecSkills at(Path specDir, String agentName) {
		return at(specDir, agentName, null);
	}

	public static AgentSpecSkills at(Path specDir, String agentName, SkillScriptExecutionEngine scriptEngine) {
		List<String> notes = new ArrayList<>();
		List<LlmReference> references = new ArrayList<>();
		Map<String, LlmReference> carried = new LinkedHashMap<>();
		Map<String, Path> servedBy = new LinkedHashMap<>();
		Container own = load(ownReferenceName(agentName), specDir.resolve("skills"), scriptEngine, notes);
		Container shared = load(SHARED_REFERENCE_NAME, specDir.toAbsolutePath().getParent().resolve("skills"),
				scriptEngine, notes);
		// Own first: putIfAbsent is what makes an own copy shadow a shared one.
		for (Container container : List.of(own, shared)) {
			references.add(container.reference());
			for (Map.Entry<String, Path> skill : container.folders().entrySet()) {
				LlmReference previous = carried.putIfAbsent(skill.getKey(), container.reference());
				if (previous != null && previous != container.reference()) {
					notes.add("skill '" + skill.getKey() + "' served by " + servedBy.get(skill.getKey())
							+ "; the copy in " + skill.getValue() + " is shadowed by it");
				}
				else {
					servedBy.putIfAbsent(skill.getKey(), skill.getValue());
				}
			}
		}
		references.removeIf((reference) -> carried.values().stream().noneMatch((held) -> held == reference));
		Map<String, LlmReference> scriptFree = new LinkedHashMap<>();
		for (Map.Entry<String, LlmReference> skill : carried.entrySet()) {
			scriptFree.put(skill.getKey(), readingOf(skill.getValue(), own, shared));
		}
		if (!carried.isEmpty()) {
			notes.add(scriptState(carried, scriptEngine));
		}
		return new AgentSpecSkills(references, carried, scriptFree, notes);
	}

	private static LlmReference readingOf(LlmReference container, Container own, Container shared) {
		if (container == own.reference()) {
			return own.reading();
		}
		return (container == shared.reference()) ? shared.reading() : container;
	}

	/**
	 * The reference name this definition's own skills are offered under.
	 * @param agentName the definition's name
	 * @return the container name, which is also the tool-name prefix on the wire
	 */
	public static String ownReferenceName(String agentName) {
		return agentName + "-skills";
	}

	/**
	 * The references to put in front of this definition's steps.
	 * @return the containers that hold at least one carried skill
	 */
	public List<LlmReference> references() {
		return this.references;
	}

	/**
	 * The skills this definition can answer a declaration with, by the name the spec
	 * writes.
	 * @return carried name to the container that holds it
	 */
	public Map<String, LlmReference> carried() {
		return this.carried;
	}

	// The platform's SkillFilter is consulted by nothing on this version, so the engine
	// is the only lever.
	public Map<String, LlmReference> scriptFree() {
		return this.scriptFree;
	}

	/**
	 * What the run has to say about this definition's skills: folders the loader refused,
	 * names served by a shadowing copy, and the script state in force.
	 * @return the report lines
	 */
	public List<String> notes() {
		return this.notes;
	}

	private static Container load(String referenceName, Path folder, SkillScriptExecutionEngine scriptEngine,
			List<String> notes) {
		if (!Files.isDirectory(folder)) {
			Skills empty = new Skills(referenceName, "no skills at " + folder, List.of());
			return new Container(empty, empty, Map.of());
		}
		Skills skills = new Skills(referenceName, "Skills carried by " + folder, List.of())
			.withLocalSkills(folder.toString());
		if (scriptEngine != null) {
			skills = skills.withScriptExecutionEngine(scriptEngine);
		}
		Map<String, Path> folders = new LinkedHashMap<>();
		Set<Path> loaded = new LinkedHashSet<>();
		for (LoadedSkill skill : skills.getSkills()) {
			Path skillFolder = skill.getBasePath().toAbsolutePath().normalize();
			folders.put(skill.getName(), skillFolder);
			loaded.add(skillFolder);
		}
		for (Path candidate : skillFolders(folder)) {
			if (!loaded.contains(candidate)) {
				notes.add("skill folder refused by the loader: " + candidate);
			}
		}
		// Only once an engine is claiming languages: with none selected the state line
		// already says scripts do not run, and naming every script in the spec would read
		// as a list of refusals for a run that was never offered any.
		if (scriptEngine != null && !scriptEngine.supportedLanguages().isEmpty()) {
			scriptsTheEngineWillNotRun(skills, scriptEngine, notes);
		}
		// The twin is the same container with the platform's no-op engine, which is the
		// only way this version of Skills offers a skill without offering its scripts:
		// the loaded list and the reference name both survive, so the wire prefix does
		// not change. With no engine selected there is nothing to take off, and the
		// twin is the container itself.
		return new Container(skills,
				(scriptEngine != null) ? skills.withScriptExecutionEngine(NoOpExecutionEngine.INSTANCE) : skills,
				folders);
	}

	private static Set<Path> skillFolders(Path folder) {
		Set<Path> found = new LinkedHashSet<>();
		try (Stream<Path> children = Files.list(folder)) {
			children.filter(Files::isDirectory)
				.map((child) -> child.toAbsolutePath().normalize())
				.filter((child) -> Files.isRegularFile(child.resolve("SKILL.md")))
				.forEach(found::add);
		}
		catch (IOException ex) {
			// Unreadable: the loader's own refusal of the directory shows up as every
			// skill
			// it expected missing from the loaded set, which is the same disclosure.
			return found;
		}
		return found;
	}

	// The platform drops unrunnable scripts in silence; this asks the engine up front and
	// names the refusal.
	private static void scriptsTheEngineWillNotRun(Skills skills, SkillScriptExecutionEngine scriptEngine,
			List<String> notes) {
		for (LoadedSkill skill : skills.getSkills()) {
			for (String fileName : skill.listResources(ResourceType.SCRIPTS)) {
				ScriptLanguage language = ScriptLanguage.Companion.fromFileName(fileName);
				if (language == null) {
					notes.add("script '" + fileName + "' of skill '" + skill.getName() + "' (extension '"
							+ extension(fileName)
							+ "') is no language the platform knows, so it is offered as no tool");
					continue;
				}
				ScriptExecutionResult.Denied refusal = scriptEngine
					.validate(new SkillScript(skill.getName(), fileName, language, skill.getBasePath()));
				if (refusal != null) {
					notes.add("script '" + fileName + "' of skill '" + skill.getName() + "' (" + language.name()
							+ ") is refused by the engine, so it is offered as no tool: " + refusal.getReason());
				}
			}
		}
	}

	private static String extension(String fileName) {
		int dot = fileName.lastIndexOf('.');
		return (dot < 0) ? "" : fileName.substring(dot + 1);
	}

	// The state is named as a switch, not left as an absence a reader would attribute to
	// the trust tier.
	private static String scriptState(Map<String, LlmReference> carried, SkillScriptExecutionEngine scriptEngine) {
		Set<String> carriers = new LinkedHashSet<>();
		carried.values()
			.stream()
			.filter(Skills.class::isInstance)
			.map(Skills.class::cast)
			.flatMap((skills) -> skills.getSkills().stream())
			.filter(LoadedSkill::hasScripts)
			.map(LoadedSkill::getName)
			.forEach(carriers::add);
		boolean offered = (scriptEngine != null) && !scriptEngine.supportedLanguages().isEmpty();
		String state = (offered) ? "offered as tools by the engine " + SCRIPT_ENGINE_PROPERTY + " selects"
				: "not executed (switch " + SCRIPT_ENGINE_PROPERTY + " selects an engine)";
		// The carriers are named, not just counted: a run that executed a script also
		// says which skill it came from, and the two lines only line up if this one
		// names the skills that could have been called.
		return "skill scripts: "
				+ (carriers.isEmpty() ? "none carried" : "this spec carries them (" + String.join(", ", carriers) + ")")
				+ ", " + state + ceiling(scriptEngine) + environment(scriptEngine, offered);
	}

	private static String ceiling(SkillScriptExecutionEngine scriptEngine) {
		if (!(scriptEngine instanceof RecordingScriptExecutionEngine recording)) {
			return "";
		}
		int cap = recording.outputCap();
		return "; script output cap: "
				+ ((cap > 0) ? cap + " characters per call" : "none — what a script prints passes whole");
	}

	// A confined engine is built only via ScriptEngineConfig#hostEngine; a boot that
	// cannot reach it is refused.
	private static String environment(SkillScriptExecutionEngine scriptEngine, boolean offered) {
		if (!offered || !(ScriptEngineConfig.underlying(scriptEngine) instanceof ProcessSkillScriptExecutionEngine)) {
			return "";
		}
		return "; script environment: the engine's allowlist ["
				+ String.join(", ", ProcessSkillScriptExecutionEngine.Companion.getSAFE_ENV_ALLOWLIST())
				+ "] plus the run's input and output directories — the engine this selection installs is built with"
				+ " host inheritance switched off, by a constructor reached by shape rather than by name, so a host"
				+ " variable outside the list is absent from the child process except what the interpreter re-exports"
				+ " of its own accord";
	}

	private record Container(Skills reference, Skills reading, Map<String, Path> folders) {
	}

}
