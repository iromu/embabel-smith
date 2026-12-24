/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.blueprint;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

public class BlueprintLoader {

	/**
	 * Deliberately a different, smaller boundary than the corpus cap in
	 * {@link BusinessProcessDiscovery}.
	 */
	private static final int MAX_CHARS = 200_000;

	public String resolve(String text, String path) {
		if (path != null && !path.isBlank()) {
			Path resolved = expandHome(path.trim());
			if (Files.isDirectory(resolved)) {
				return readDocs(resolved);
			}
			// A single document named outright is the corpus itself — the blueprint a
			// build points at is often one file, not a folder of them.
			if (Files.isRegularFile(resolved)) {
				return read(resolved);
			}
			throw new IllegalArgumentException("Not a file or directory: " + resolved);
		}
		return (text == null || text.isBlank()) ? null : text;
	}

	private String readDocs(Path dir) {
		List<Path> files;
		try (Stream<Path> walk = Files.walk(dir)) {
			files = walk.filter(Files::isRegularFile)
				.filter(BlueprintLoader::isDoc)
				.sorted(Comparator.comparing(Path::toString))
				.toList();
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to read docs from " + dir + ": " + ex.getMessage(), ex);
		}
		if (files.isEmpty()) {
			throw new IllegalArgumentException("No document files (.md/.markdown/.txt) under " + dir);
		}
		StringBuilder corpus = new StringBuilder();
		for (Path file : files) {
			String name = dir.relativize(file).toString();
			String body = read(file);
			if (corpus.length() + body.length() > MAX_CHARS) {
				corpus.append("\n\n[corpus truncated at ")
					.append(MAX_CHARS)
					.append(" characters; ")
					.append(name)
					.append(" and later files were not included]\n");
				break;
			}
			corpus.append("\n\n--- ").append(name).append(" ---\n").append(body);
		}
		return corpus.toString().strip();
	}

	private static String read(Path file) {
		try {
			return Files.readString(file);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to read " + file + ": " + ex.getMessage(), ex);
		}
	}

	private static boolean isDoc(Path file) {
		String name = file.getFileName().toString().toLowerCase();
		return name.endsWith(".md") || name.endsWith(".markdown") || name.endsWith(".txt");
	}

	private static Path expandHome(String p) {
		if (p.equals("~")) {
			return Path.of(System.getProperty("user.home"));
		}
		if (p.startsWith("~/")) {
			return Path.of(System.getProperty("user.home"), p.substring(2));
		}
		return Path.of(p);
	}

}
