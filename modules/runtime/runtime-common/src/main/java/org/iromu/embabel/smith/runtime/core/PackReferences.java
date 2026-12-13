/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.embabel.agent.api.reference.LiteralText;
import com.embabel.agent.api.reference.LlmReference;
import com.embabel.agent.api.reference.SpringResource;
import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.skills.Skills;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import com.embabel.agent.tools.file.LocalDirectory;
import org.iromu.embabel.smith.specformat.io.Yaml;

public final class PackReferences {

	/** The file a pack declares its non-skill references in. */
	public static final String REFERENCES_FILE = "references.yml";

	/** The form in which a reference's tools are listed under their prefixed names. */
	public static final String DIRECT = "direct";

	/** The form in which a reference is listed as one facade tool. */
	public static final String FACADE = "unfolding";

	/** The kinds this runtime can construct, in the order a refusal lists them. */
	private static final Set<String> KINDS = new TreeSet<>(Set.of("skills", "directory", "document", "brief"));

	/** The kinds that need a path to construct from; a brief carries its own text. */
	private static final Set<String> PATH_BACKED_KINDS = Set.of("skills", "directory", "document");

	private final List<LlmReference> references;

	private final Map<String, LlmReference> carried;

	private final Map<String, String> forms;

	private final Set<String> scriptsAskedFor;

	private final List<String> notes;

	private PackReferences(Map<String, LlmReference> carried, Map<String, String> forms, Set<String> scriptsAskedFor,
			List<String> notes) {
		this.carried = Map.copyOf(carried);
		this.forms = Map.copyOf(forms);
		this.scriptsAskedFor = Set.copyOf(scriptsAskedFor);
		this.notes = List.copyOf(notes);
		List<LlmReference> distinct = new ArrayList<>();
		for (LlmReference reference : carried.values()) {
			if (distinct.stream().noneMatch((held) -> held == reference)) {
				distinct.add(reference);
			}
		}
		this.references = List.copyOf(distinct);
	}

	public static PackReferences at(Path packDir, String agentName) {
		return at(packDir, agentName, Set.of());
	}

	public static PackReferences at(Path packDir, String agentName, Set<String> unfolded) {
		return at(packDir, agentName, unfolded, null);
	}

	public static PackReferences at(Path packDir, String agentName, Set<String> unfolded,
			SkillScriptExecutionEngine scriptEngine) {
		List<String> notes = new ArrayList<>();
		PackSkills skills = PackSkills.at(packDir, agentName, scriptEngine);
		// Skills' disclosures lead: a refused folder is a fact whatever the file says.
		notes.addAll(skills.notes());
		Map<String, LlmReference> carried = new LinkedHashMap<>(skills.carried());
		Map<String, String> owners = new LinkedHashMap<>();
		Set<String> scripted = new LinkedHashSet<>();
		Set<String> fileUnfolded = new LinkedHashSet<>();
		carried.keySet().forEach((name) -> owners.put(prefixOf(name), "skill '" + name + "'"));
		for (Declared declared : read(packDir, notes)) {
			LlmReference value = construct(declared, packDir, notes, scriptEngine);
			if (value == null) {
				continue;
			}
			String owner = owners.get(prefixOf(declared.name()));
			if (owner != null) {
				notes.add("reference '" + declared.name() + "' and " + owner + " both sanitize to the tool prefix '"
						+ prefixOf(declared.name()) + "', so only the first is carried");
				continue;
			}
			owners.put(prefixOf(declared.name()), "reference '" + declared.name() + "'");
			carried.put(declared.name(), value);
			if (honoursScripts(declared)) {
				scripted.add(declared.name());
			}
			if (declared.unfolding()) {
				fileUnfolded.add(declared.name());
			}
		}
		// The pack's own `unfolding: true` survives whatever the caller passes.
		Set<String> askedForFacade = new LinkedHashSet<>(unfolded);
		askedForFacade.addAll(fileUnfolded);
		Map<LlmReference, LlmReference> facaded = new IdentityHashMap<>();
		Set<String> chosen = new LinkedHashSet<>();
		for (Map.Entry<String, LlmReference> held : carried.entrySet()) {
			if (!askedForFacade.contains(held.getKey()) || facaded.containsKey(held.getValue())) {
				continue;
			}
			chosen.add(held.getKey());
			int listed = LlmReference.prefixedTools(held.getValue()).size();
			if (listed == 0) {
				notes.add("unfolding asked for reference '" + held.getKey()
						+ "', which offers no tools to hide, so it stays listed directly");
				continue;
			}
			facaded.put(held.getValue(), held.getValue().withUnfolding());
			notes.add("reference '" + held.getValue().getName() + "' offered behind its unfolding facade: one tool "
					+ "listed where " + listed + " would be listed directly");
		}
		for (String asked : new TreeSet<>(askedForFacade)) {
			if (!chosen.contains(asked) && !carried.containsKey(asked)) {
				notes.add("unfolding asked for '" + asked + "', which this definition carries nothing under");
			}
		}
		Map<String, LlmReference> shaped = new LinkedHashMap<>();
		Map<String, String> forms = new LinkedHashMap<>();
		carried.forEach((name, reference) -> {
			LlmReference value = facaded.getOrDefault(reference, reference);
			shaped.put(name, value);
			forms.put(name, (facaded.containsKey(reference)) ? FACADE : DIRECT);
		});
		return new PackReferences(shaped, forms, scripted, notes);
	}

	/**
	 * The references to put in front of this definition's steps, each already in the form
	 * it is offered in.
	 * @return the references, in the order they were read
	 */
	public List<LlmReference> references() {
		return this.references;
	}

	/**
	 * The names this definition can answer a declaration with, as {@link PackSkills}
	 * spells them.
	 * @return carried name to the reference that holds it
	 */
	public Map<String, LlmReference> carried() {
		return this.carried;
	}

	/**
	 * Which shape each carried name was offered in — a facade and a direct listing are
	 * indistinguishable from the attached names alone.
	 * @return carried name to {@link #DIRECT} or {@link #FACADE}
	 */
	public Map<String, String> forms() {
		return this.forms;
	}

	public Set<String> scriptsAskedFor() {
		return this.scriptsAskedFor;
	}

	/**
	 * What the run has to say about this definition's references: entries it refused to
	 * construct, and the references it offered behind a facade.
	 * @return the report lines
	 */
	public List<String> notes() {
		return this.notes;
	}

	private static List<Declared> read(Path packDir, List<String> notes) {
		Path file = packDir.resolve(REFERENCES_FILE);
		if (!Files.isRegularFile(file)) {
			return List.of();
		}
		Map<?, ?> root;
		try {
			root = Yaml.mapper().readValue(Files.readString(file), Map.class);
		}
		catch (IOException | RuntimeException ex) {
			notes.add(REFERENCES_FILE + " could not be read as a list of references: " + ex.getMessage());
			return List.of();
		}
		Object listed = (root != null) ? root.get("references") : null;
		if (!(listed instanceof List<?> entries)) {
			notes.add(REFERENCES_FILE + " carries no references list, so the pack declares nothing to construct");
			return List.of();
		}
		List<Declared> declared = new ArrayList<>();
		for (Object entry : entries) {
			if (!(entry instanceof Map<?, ?> fields)) {
				notes.add(REFERENCES_FILE + " lists a reference that is not a name, kind and path");
				continue;
			}
			String name = text(fields.get("name"));
			declared.add(new Declared(name, text(fields.get("kind")), text(fields.get("path")),
					switchOf(fields.get("scripts"), "scripts", name, "scripts are not asked for", notes), switchOf(
							fields.get("unfolding"), "unfolding", name, "the reference stays listed directly", notes)));
		}
		return declared;
	}

	// A quoted "true" would quietly not get the switch, so a non-boolean value is said
	// rather than read as false.
	private static boolean switchOf(Object value, String field, String name, String consequence, List<String> notes) {
		if (value == null) {
			return false;
		}
		if (value instanceof Boolean switchValue) {
			return switchValue;
		}
		notes.add("reference '" + name + "' declares " + field + ": " + value + ", which is neither true nor false, so "
				+ consequence);
		return false;
	}

	private static boolean honoursScripts(Declared declared) {
		return declared.scripts() && "skills".equals(declared.kind());
	}

	private static LlmReference construct(Declared declared, Path packDir, List<String> notes,
			SkillScriptExecutionEngine scriptEngine) {
		if (declared.name() == null || declared.name().isBlank()) {
			notes.add("a reference in " + REFERENCES_FILE + " carries no name, so no step can ask for it");
			return null;
		}
		if (declared.kind() == null || !KINDS.contains(declared.kind())) {
			notes.add("reference '" + declared.name() + "' declares kind '" + declared.kind() + "', which this runtime "
					+ "cannot construct. The kinds it can are " + KINDS);
			return null;
		}
		Path target = (declared.path() != null && !declared.path().isBlank())
				? packDir.resolve(declared.path()).toAbsolutePath().normalize() : null;
		if (PATH_BACKED_KINDS.contains(declared.kind())) {
			if (target == null) {
				notes.add("reference '" + declared.name() + "' of kind '" + declared.kind()
						+ "' declares no path to construct from");
				return null;
			}
			boolean carried = "document".equals(declared.kind()) ? Files.isRegularFile(target)
					: Files.isDirectory(target);
			if (!carried) {
				notes.add("reference '" + declared.name() + "' of kind '" + declared.kind() + "' points at '"
						+ declared.path() + "', which the pack does not carry");
				return null;
			}
		}
		if (declared.scripts() && !honoursScripts(declared)) {
			notes.add("reference '" + declared.name() + "' asks for scripts, which kind '" + declared.kind()
					+ "' does not offer; only a skills folder hands out script tools");
		}
		return switch (declared.kind()) {
			case "skills" -> skills(declared.name(), target, notes, honoursScripts(declared) ? scriptEngine : null);
			case "directory" -> directory(declared.name(), target);
			case "document" -> document(declared.name(), target);
			default -> brief(declared.name(), target, notes);
		};
	}

	private static LlmReference skills(String name, Path folder, List<String> notes,
			SkillScriptExecutionEngine scriptEngine) {
		Skills skills = new Skills(name, "Skills carried by " + folder, List.of());
		try {
			Skills loaded = skills.withLocalSkills(folder.toString());
			return (scriptEngine != null) ? loaded.withScriptExecutionEngine(scriptEngine) : loaded;
		}
		catch (RuntimeException ex) {
			notes.add("skills folder " + folder + " was refused: " + ex.getMessage());
			return skills;
		}
	}

	// LocalDirectoryReference has empty tools(); the declared name is what the
	// validator's prefix arithmetic assumes.
	private static LlmReference directory(String name, Path folder) {
		String description = "Files under " + folder.getFileName() + " carried by the pack";
		String usage = "The folder travels with the pack and is read-only. List and read it with the tools prefixed "
				+ "with this reference's name; paths outside it are refused.";
		LocalDirectory view = new LocalDirectory(folder.toString(), description, usage);
		return LlmReference.of(name, description, Tool.fromInstance(view), usage);
	}

	private static LlmReference document(String name, Path file) {
		return new SpringResource("file:" + file, name, "Document " + file.getFileName() + " carried by the pack");
	}

	private static LlmReference brief(String name, Path file, List<String> notes) {
		String text = "";
		if (file == null) {
			notes.add("brief '" + name + "' declares no path, so it contributes no text");
		}
		else if (Files.isRegularFile(file)) {
			try {
				text = Files.readString(file);
			}
			catch (IOException ex) {
				notes.add("brief '" + name + "' could not be read from " + file);
			}
		}
		else {
			notes.add("brief '" + name + "' points at " + file
					+ ", which the pack does not carry, so it contributes no " + "text");
		}
		return new LiteralText(name, "Brief carried by the pack", text);
	}

	private static String prefixOf(String name) {
		return name.replaceAll("[^a-zA-Z0-9]", "_").toLowerCase(Locale.ROOT);
	}

	private static String text(Object value) {
		return (value instanceof String string) ? string : null;
	}

	private record Declared(String name, String kind, String path, boolean scripts, boolean unfolding) {
	}

}
