/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

public final class AgentSpecSkillFiles {

	/**
	 * The file extensions a skill folder's text files carry; everything else is skipped.
	 */
	private static final Set<String> TEXT_EXTENSIONS = Set.of("md", "js", "mjs", "cjs", "json", "yml", "yaml", "txt");

	private AgentSpecSkillFiles() {
	}

	/**
	 * The text files a spec directory carries in its {@code skills/} folders, keyed by
	 * the path within the spec ({@code skills/<name>/<file>}). The spec's own
	 * {@code skills/} shadows the immediate parent's per skill name, matching the
	 * runtime's resolution.
	 * @param specDir the spec directory — the one holding {@code manifest.yml}
	 * @return the files, path-ordered; empty when the spec carries no skill folder
	 * @throws IOException when the skill folders cannot be listed
	 */
	public static Map<String, String> capture(Path specDir) throws IOException {
		Map<String, String> files = new TreeMap<>();
		Path parent = specDir.toAbsolutePath().getParent();
		// Shared first, then own: an own skill name replaces the shared copy's files,
		// which is
		// the shadowing the runtime applies.
		files.putAll(readSkillsFolder((parent != null) ? parent.resolve("skills") : null));
		files.putAll(readSkillsFolder(specDir.resolve("skills")));
		return files;
	}

	public static void restore(Map<String, String> files, Path specDir) throws IOException {
		Path base = specDir.toAbsolutePath().normalize();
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
	 * their path within the spec. A skill folder is an immediate subdirectory carrying a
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
			for (Path file : walk.filter(Files::isRegularFile)
				.filter(AgentSpecSkillFiles::isTextFile)
				.sorted()
				.toList()) {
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
