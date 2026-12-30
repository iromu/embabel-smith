/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.io.Yaml;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The prescribed skill documents an ingest saw, snapshotted at ingest and keyed by spec
 * name: an own skills copy shadows the parent's shared one, each skill answers to its
 * front-matter name with the folder name as fallback, and the runtime's own skills folder
 * lands in a registry-level fallback for spec-name lookups. A lookup naming a content
 * hash other than the snapshotted one misses: the registry never answers for a version it
 * did not see.
 *
 * @author Ivan Rodriguez
 */
public final class SkillPrescriptions {

	private static final Logger log = LoggerFactory.getLogger(SkillPrescriptions.class);

	private static final SkillPrescriptions EMPTY = new SkillPrescriptions(Map.of(), Map.of());

	private final Map<String, Prescription> bySpecName;

	private final Map<String, String> runtimeSkills;

	private SkillPrescriptions(Map<String, Prescription> bySpecName, Map<String, String> runtimeSkills) {
		this.bySpecName = Map.copyOf(bySpecName);
		this.runtimeSkills = Map.copyOf(runtimeSkills);
	}

	/** The registry of an ingest that saw no skill documents. */
	public static SkillPrescriptions empty() {
		return EMPTY;
	}

	/**
	 * Snapshots the skill documents of every resolved spec, as the runtime's ingest does.
	 * @param specs the source's resolved specs, with their ingest-time hashes
	 * @return the registry
	 */
	public static SkillPrescriptions snapshot(List<ResolvedSpec> specs) {
		return snapshot(specs, null);
	}

	/**
	 * Snapshots the skill documents of every resolved spec, plus the runtime's own skills
	 * folder.
	 * @param specs the source's resolved specs, with their ingest-time hashes
	 * @param runtimeSkillsFolder the folder the runtime's own skills load from, null
	 * where the runtime carries none; its documents land in a registry-level fallback
	 * @return the registry
	 */
	public static SkillPrescriptions snapshot(List<ResolvedSpec> specs, Path runtimeSkillsFolder) {
		Map<String, Prescription> bySpecName = new LinkedHashMap<>();
		for (ResolvedSpec spec : specs) {
			Map<String, String> skillTexts = new LinkedHashMap<>();
			for (Path folder : skillFolders(spec.root())) {
				snapshotSkill(folder, skillTexts);
			}
			// First snapshot of a spec name wins, matching the ingest's own first-wins
			// posture for a duplicate spec name.
			bySpecName.putIfAbsent(spec.name(), new Prescription(spec.contentHash(), skillTexts));
		}
		Map<String, String> runtimeSkills = new LinkedHashMap<>();
		if (runtimeSkillsFolder != null) {
			for (Path folder : skillFolderOf(runtimeSkillsFolder)) {
				snapshotSkill(folder, runtimeSkills);
			}
		}
		return new SkillPrescriptions(bySpecName, runtimeSkills);
	}

	/**
	 * The prescribed text of one skill, for the spec version the snapshot saw. A skill
	 * the named spec does not carry falls back to the runtime's own skills, which every
	 * step of every agent is offered.
	 * @param specName the spec's name
	 * @param skillName the skill's name as the folder and the front matter carry it
	 * @return the skill's SKILL.md text, or empty when neither the spec nor the runtime
	 * skills carry it
	 */
	public Optional<String> prescription(String specName, String skillName) {
		Prescription held = this.bySpecName.get(specName);
		if (held != null) {
			String text = held.skillTexts().get(skillName);
			if (text != null) {
				return Optional.of(text);
			}
		}
		return Optional.ofNullable(this.runtimeSkills.get(skillName));
	}

	/**
	 * The prescribed text of one skill, but only for the spec version its ingest-time
	 * hash names: anything else misses. The runtime-folder fallback does not answer here:
	 * those documents carry no spec hash.
	 * @param specName the spec's name
	 * @param contentHash the spec's hash at ingest
	 * @param skillName the skill's name as the folder and the front matter carry it
	 * @return the skill's SKILL.md text, or empty when the hash or the skill is not the
	 * snapshotted one
	 */
	public Optional<String> prescription(String specName, String contentHash, String skillName) {
		Prescription held = this.bySpecName.get(specName);
		if ((held == null) || !held.contentHash().equals(contentHash)) {
			return Optional.empty();
		}
		return Optional.ofNullable(held.skillTexts().get(skillName));
	}

	// The spec's own skills/ and the folder one level up's shared skills/, in the order
	// AgentSpecSkills loads them: own first, so an own copy shadows a shared one.
	private static List<Path> skillFolders(Path specRoot) {
		List<Path> folders = new ArrayList<>();
		folders.addAll(skillFolderOf(specRoot.resolve("skills")));
		folders.addAll(skillFolderOf(specRoot.toAbsolutePath().getParent().resolve("skills")));
		return folders;
	}

	private static List<Path> skillFolderOf(Path skillsDir) {
		if (!Files.isDirectory(skillsDir)) {
			return List.of();
		}
		try (Stream<Path> children = Files.list(skillsDir)) {
			return children.filter(Files::isDirectory)
				.filter((child) -> Files.isRegularFile(child.resolve("SKILL.md")))
				.sorted()
				.toList();
		}
		catch (IOException ex) {
			// One unreadable folder degrades the snapshot, not the ingest: the loaders
			// skip an unloadable skill the same way and the rest of the snapshot stands.
			log.warn("skills folder skipped in the snapshot: {} ({})", skillsDir, ex.getMessage());
			return List.of();
		}
	}

	// One skill at a time: an unreadable SKILL.md skips that skill with a warning, so a
	// single bad document cannot abort the whole snapshot.
	private static void snapshotSkill(Path folder, Map<String, String> into) {
		String folderName = folder.getFileName().toString();
		String text = read(folder.resolve("SKILL.md"));
		if (text == null) {
			return;
		}
		// Keyed by the name the skill declares — the name a step reference carries —
		// with the folder name kept as a fallback key, mirroring how AgentSpecSkills and
		// AgentSpecValidator resolve a skill's name. Own-first insertion is what makes
		// an own copy shadow a shared one.
		String declared = declaredSkillName(text, folderName);
		into.putIfAbsent(declared, text);
		into.putIfAbsent(folderName, text);
	}

	private static String declaredSkillName(String text, String folderName) {
		try {
			String frontMatter = frontMatter(text);
			if (frontMatter == null) {
				return folderName;
			}
			Map<?, ?> meta = Yaml.mapper().readValue(frontMatter, Map.class);
			Object name = meta.get("name");
			return (name instanceof String declared && !declared.isBlank()) ? declared.trim() : folderName;
		}
		catch (RuntimeException ex) {
			return folderName;
		}
	}

	// The YAML block delimited by a leading pair of --- lines, or null when the document
	// does not open with one: the same shape AgentSpecValidator reads.
	private static String frontMatter(String content) {
		String[] lines = content.split("\\R");
		if (lines.length < 2 || !lines[0].strip().equals("---")) {
			return null;
		}
		StringBuilder body = new StringBuilder();
		for (int i = 1; i < lines.length; i++) {
			if (lines[i].strip().equals("---")) {
				return body.toString();
			}
			body.append(lines[i]).append('\n');
		}
		return null;
	}

	private static String read(Path file) {
		try {
			return Files.readString(file, StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			log.warn("skill document skipped in the snapshot: {} ({})", file, ex.getMessage());
			return null;
		}
	}

	private record Prescription(String contentHash, Map<String, String> skillTexts) {
	}

}
