/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.blueprint;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

public class BusinessProcessDiscovery {

	/**
	 * Hard cap on the corpus this loader presents, in characters (~300K). The cap on the
	 * corpus a generation runs from is a different, smaller boundary in
	 * {@link BlueprintLoader}; the two are deliberately not the same value.
	 */
	private static final int MAX_CHARS = 300_000;

	public DiscoverResult load(String path, String url) {
		if (path != null && !path.isBlank()) {
			Path dir = expandHome(path.trim());
			if (!Files.isDirectory(dir)) {
				throw new IllegalArgumentException("Not a directory: " + dir);
			}
			return new DiscoverResult("folder", dir.toString(), readDocs(dir));
		}
		if (url != null && !url.isBlank()) {
			Path dir = cloneRepo(url.trim());
			try {
				return new DiscoverResult("git", url.trim(), readDocs(dir));
			}
			finally {
				deleteQuietly(dir);
			}
		}
		throw new IllegalArgumentException("Provide a docs path or a repository URL.");
	}

	// The same set BlueprintLoader assembles from: fewer extensions here than there would
	// make a document generation reads vanish at the discovery step.
	private Map<String, String> readDocs(Path root) {
		List<Path> files;
		try (Stream<Path> walk = Files.walk(root)) {
			files = walk.filter(Files::isRegularFile).filter((p) -> {
				String n = p.getFileName().toString().toLowerCase();
				return n.endsWith(".md") || n.endsWith(".markdown") || n.endsWith(".txt");
			}).sorted(Comparator.comparing(Path::toString)).toList();
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to read docs from " + root + ": " + ex.getMessage(), ex);
		}
		Map<String, String> docs = new LinkedHashMap<>();
		int total = 0;
		for (Path file : files) {
			if (total > MAX_CHARS) {
				break;
			}
			String name = root.relativize(file).toString();
			String body;
			try {
				body = Files.readString(file);
			}
			catch (IOException ex) {
				continue;
			}
			docs.put(name, body);
			total += body.length();
		}
		if (docs.isEmpty()) {
			throw new IllegalArgumentException(
					"No business-process documents (.md/.markdown/.txt) found under " + root);
		}
		return docs;
	}

	/**
	 * The caller owns the returned temp directory and is expected to delete it when done.
	 */
	static Path cloneRepo(String url) {
		Path dir;
		try {
			dir = Files.createTempDirectory("embabel-smith-discover-");
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to create a temp dir for the clone: " + ex.getMessage(), ex);
		}
		try {
			runClone(url, dir);
		}
		catch (IllegalStateException ex) {
			// The caller never received the directory, so no cleanup downstream of this
			// call can reach it — and a failed clone is a timeout or an unreadable URL,
			// which is exactly the run that repeats.
			deleteQuietly(dir);
			throw ex;
		}
		return dir;
	}

	private static void runClone(String url, Path dir) {
		try {
			ProcessBuilder pb = cloneProcess(url, dir);
			// The clone's output rides a file, not a pipe: a stalled clone holding the
			// pipe open would block a reader forever, and the timeout could never fire.
			Path log = Files.createTempFile("embabel-smith-clone-", ".log");
			try {
				pb.redirectOutput(ProcessBuilder.Redirect.to(log.toFile()));
				Process process = pb.start();
				boolean finished = process.waitFor(180, TimeUnit.SECONDS);
				if (!finished) {
					process.destroyForcibly();
					throw new IllegalStateException("git clone timed out for " + url);
				}
				String output = Files.readString(log);
				if (process.exitValue() != 0) {
					throw new IllegalStateException("git clone failed for " + url + ": " + output.trim());
				}
			}
			finally {
				Files.deleteIfExists(log);
			}
		}
		catch (IOException ex) {
			throw new IllegalStateException("git clone failed for " + url + ": " + ex.getMessage(), ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("git clone interrupted for " + url, ex);
		}
	}

	/**
	 * A leftover temp directory is a worse outcome than an aborted cleanup, so every
	 * failure is ignored.
	 */
	static void deleteQuietly(Path dir) {
		if (dir == null || !Files.exists(dir)) {
			return;
		}
		try (Stream<Path> walk = Files.walk(dir)) {
			walk.sorted(Comparator.reverseOrder()).forEach((path) -> {
				try {
					Files.delete(path);
				}
				catch (IOException ignored) {
					// best-effort cleanup of a temp directory
				}
			});
		}
		catch (IOException ignored) {
			// best-effort cleanup of a temp directory
		}
	}

	/**
	 * Non-interactive by design: a private repo must fail rather than wait for
	 * credentials nobody can type.
	 */
	static ProcessBuilder cloneProcess(String url, Path dir) {
		ProcessBuilder pb = new ProcessBuilder("git", "-c", "core.askpass=false", "clone", "--depth", "1", url,
				dir.toString());
		pb.environment().put("GIT_TERMINAL_PROMPT", "0");
		pb.redirectErrorStream(true);
		return pb;
	}

	static Path expandHome(String p) {
		if (p.equals("~")) {
			return Path.of(System.getProperty("user.home"));
		}
		if (p.startsWith("~/")) {
			return Path.of(System.getProperty("user.home"), p.substring(2));
		}
		return Path.of(p);
	}

	public record DiscoverResult(String sourceType, String location, Map<String, String> docs) {
	}

}
