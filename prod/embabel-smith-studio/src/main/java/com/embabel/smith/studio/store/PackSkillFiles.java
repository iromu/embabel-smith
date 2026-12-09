/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.store;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Reads the files a pack carries in its {@code skills/} folder, so the studio can store
 * them beside the pack and let the SKILL box edit them. The folders read are the ones the
 * runtime itself resolves a step's {@code references} against — the pack's own
 * {@code skills/} and the immediate parent's, with the pack's own copy shadowing a shared
 * name — the resolution {@code PackSkills.at} applies at run time; this reads the same
 * folders' text so the two never disagree about which skill a name resolves to.
 *
 * <p>
 * Only text files are read: a skill folder may carry binary assets, and reading one as
 * text both corrupts it and fails the whole capture. The extensions below are the ones a
 * skill actually carries — the {@code SKILL.md} and its markdown documents, the
 * JavaScript scripts, and the {@code evals.json} / {@code lifecycle.yml} sidecars.
 *
 * @author Ivan Rodriguez
 */
public final class PackSkillFiles {

	/**
	 * The file extensions a skill folder's text files carry; everything else is skipped.
	 */
	private static final Set<String> TEXT_EXTENSIONS = Set.of("md", "js", "mjs", "cjs", "json", "yml", "yaml", "txt");

	private PackSkillFiles() {
	}

	/**
	 * The text files a pack directory carries in its {@code skills/} folders, keyed by
	 * the path within the pack ({@code skills/<name>/<file>}). The pack's own
	 * {@code skills/} shadows the immediate parent's per skill name, matching the
	 * runtime's resolution.
	 * @param packDir the pack directory — the one holding {@code manifest.yml}
	 * @return the files, path-ordered; empty when the pack carries no skill folder
	 * @throws IOException when the skill folders cannot be listed
	 */
	public static Map<String, String> capture(Path packDir) throws IOException {
		Map<String, String> files = new TreeMap<>();
		Path parent = packDir.toAbsolutePath().getParent();
		// Shared first, then own: an own skill name replaces the shared copy's files,
		// which is
		// the shadowing the runtime applies.
		files.putAll(readSkillsFolder((parent != null) ? parent.resolve("skills") : null));
		files.putAll(readSkillsFolder(packDir.resolve("skills")));
		return files;
	}

	/**
	 * Writes stored skill files back under a pack directory, the inverse of
	 * {@link #capture(Path)}: each entry is keyed by its path within the pack ({@code
	 * skills/<name>/<file>}) and is written there, parent directories created. This is
	 * how a pack the studio holds in storage regains the folders the runtime resolves a
	 * step's {@code references} against, so a rewritten pack — a simulate's throwaway
	 * directory — carries the skills its steps declare. An entry whose path climbs out of
	 * the pack directory is skipped: only the pack's own {@code skills/} folder is ever
	 * written.
	 * @param files the files to write, keyed by their path within the pack
	 * @param packDir the pack directory to write under
	 * @throws IOException when a file cannot be written
	 */
	public static void restore(Map<String, String> files, Path packDir) throws IOException {
		Path base = packDir.toAbsolutePath().normalize();
		for (Map.Entry<String, String> entry : files.entrySet()) {
			Path target = base.resolve(entry.getKey()).normalize();
			if (!target.startsWith(base)) {
				continue;
			}
			Files.createDirectories(target.getParent());
			Files.writeString(target, entry.getValue());
		}
	}

	/**
	 * The text files under one {@code skills/} folder, each skill folder's files keyed by
	 * their path within the pack. A skill folder is an immediate subdirectory carrying a
	 * {@code SKILL.md} — the shape the runtime's loader accepts; anything else beside it
	 * is not a skill and is left out.
	 * @param skillsDir the {@code skills/} folder to read, which need not exist
	 * @return the files, path-ordered; empty when the folder is absent
	 * @throws IOException when the folder cannot be listed
	 */
	private static Map<String, String> readSkillsFolder(Path skillsDir) throws IOException {
		Map<String, String> files = new LinkedHashMap<>();
		if ((skillsDir == null) || !Files.isDirectory(skillsDir)) {
			return files;
		}
		try (Stream<Path> skillFolders = Files.list(skillsDir)) {
			for (Path skill : skillFolders.filter(Files::isDirectory)
				.filter((skill) -> Files.isRegularFile(skill.resolve("SKILL.md")))
				.sorted()
				.toList()) {
				String name = skill.getFileName().toString();
				for (Map.Entry<String, String> entry : readTextFiles(skill).entrySet()) {
					files.put("skills/" + name + "/" + entry.getKey(), entry.getValue());
				}
			}
		}
		return files;
	}

	/**
	 * The text files under one skill folder, recursively, keyed by the path relative to
	 * it. A file that cannot be read as text — a binary asset, or one whose encoding is
	 * not UTF-8 — is skipped rather than failing the capture.
	 * @param skillDir the skill folder to read
	 * @return the files, path-ordered
	 * @throws IOException when the folder cannot be listed
	 */
	private static Map<String, String> readTextFiles(Path skillDir) throws IOException {
		Map<String, String> files = new TreeMap<>();
		try (Stream<Path> walk = Files.walk(skillDir)) {
			for (Path file : walk.filter(Files::isRegularFile).filter(PackSkillFiles::isTextFile).sorted().toList()) {
				String relative = skillDir.relativize(file).toString().replace('\\', '/');
				try {
					files.put(relative, Files.readString(file));
				}
				catch (IOException unreadable) {
					// A binary or mis-encoded file is not part of the editable text;
					// leave it out.
				}
			}
		}
		return files;
	}

	private static boolean isTextFile(Path file) {
		String fileName = file.getFileName().toString();
		int dot = fileName.lastIndexOf('.');
		if (dot < 0) {
			return false;
		}
		return TEXT_EXTENSIONS.contains(fileName.substring(dot + 1).toLowerCase());
	}

}
