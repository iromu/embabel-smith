/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.poc.alignment;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specsource.ResolvedSpec;

/**
 * P1's prototype of the prescription source: an ingest-time snapshot of the prescribed
 * skill documents, keyed by pack name and the {@code contentHash} at ingest. The pack's
 * own {@code skills/} folder and the parent's shared one are both scanned, mirroring
 * {@code PackSkills} own-then-shared. A lookup whose hash is not the snapshotted one
 * misses: the registry never answers for a pack version it did not see.
 *
 * @author Ivan Rodriguez
 */
public final class SkillPrescriptionRegistry {

	private final Map<String, Prescription> byPackName;

	private SkillPrescriptionRegistry(Map<String, Prescription> byPackName) {
		this.byPackName = Map.copyOf(byPackName);
	}

	/**
	 * Snapshots the skill documents of every resolved pack, as the runtime's ingest does.
	 * @param packs the source's resolved packs, with their ingest-time hashes
	 * @return the registry
	 */
	public static SkillPrescriptionRegistry snapshot(List<ResolvedSpec> packs) {
		Map<String, Prescription> byPackName = new LinkedHashMap<>();
		for (ResolvedSpec pack : packs) {
			Map<String, String> skillTexts = new LinkedHashMap<>();
			for (Path folder : skillFolders(pack.root())) {
				Path skillMd = folder.resolve("SKILL.md");
				if (Files.isRegularFile(skillMd)) {
					skillTexts.put(folder.getFileName().toString(), read(skillMd));
				}
			}
			byPackName.put(pack.name(), new Prescription(pack.contentHash(), skillTexts));
		}
		return new SkillPrescriptionRegistry(byPackName);
	}

	/**
	 * The prescribed text of one skill, for the pack version the snapshot saw.
	 * @param packName the pack's name
	 * @param contentHash the pack's hash at ingest — anything else misses
	 * @param skillName the skill's name as the folder and the front matter carry it
	 * @return the skill's SKILL.md text, or empty when this pack version carries no such
	 * skill
	 */
	public Optional<String> prescription(String packName, String contentHash, String skillName) {
		Prescription held = this.byPackName.get(packName);
		if ((held == null) || !held.contentHash().equals(contentHash)) {
			return Optional.empty();
		}
		return Optional.ofNullable(held.skillTexts().get(skillName));
	}

	// The pack's own skills/ and the folder one level up's shared skills/, in the order
	// PackSkills loads them: own first, so an own copy shadows a shared one.
	private static List<Path> skillFolders(Path packRoot) {
		List<Path> folders = new ArrayList<>();
		folders.addAll(skillFolderOf(packRoot.resolve("skills")));
		folders.addAll(skillFolderOf(packRoot.toAbsolutePath().getParent().resolve("skills")));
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
			throw new UncheckedIOException("cannot list " + skillsDir, ex);
		}
	}

	private static String read(Path file) {
		try {
			return Files.readString(file, StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new UncheckedIOException("cannot read " + file, ex);
		}
	}

	private record Prescription(String contentHash, Map<String, String> skillTexts) {
	}

}
