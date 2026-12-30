/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specsource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * All git commands run non-interactively against the system git CLI.
 *
 * @author Ivan Rodriguez
 */
public final class GitSpecSource implements SpecSource {

	private final String uri;

	private final String url;

	private final String ref;

	private final Path cacheRoot;

	public GitSpecSource(String uri, String url, String ref) {
		this(uri, url, ref, defaultCacheRoot());
	}

	public GitSpecSource(String uri, String url, String ref, Path cacheRoot) {
		this.uri = uri;
		this.url = url;
		this.ref = ref;
		this.cacheRoot = cacheRoot;
	}

	/**
	 * The repository location (local path or remote URL).
	 * @return the repository location (local path or remote URL)
	 */
	public String url() {
		return this.url;
	}

	/**
	 * The pinned ref, or {@code null} to follow the repository's default branch.
	 * @return the pinned ref, or {@code null} to follow the repository's default branch
	 */
	public String ref() {
		return this.ref;
	}

	/**
	 * The directory under which per-source caches live.
	 * @return the directory under which per-source caches live
	 */
	public Path cacheRoot() {
		return this.cacheRoot;
	}

	public static Path defaultCacheRoot() {
		return Path.of(System.getProperty("user.home"), ".embabel-smith", "spec-sources");
	}

	@Override
	public ResolvedSpecSource resolve() {
		Path cache = this.cacheRoot.resolve(cacheKey());
		if (!isUsableClone(cache)) {
			deleteTree(cache);
			clone(this.url, cache);
		}
		else {
			git(cache, "fetch", "--all", "--prune");
		}
		checkoutRef(cache);
		return new FolderSpecSource(this.uri, cache).resolve();
	}

	private void checkoutRef(Path cache) {
		String target = (this.ref != null) ? this.ref : defaultBranch(cache);
		try {
			git(cache, "checkout", "--force", target);
		}
		catch (SpecSourceException ex) {
			throw new SpecSourceException(
					"cannot checkout ref '" + target + "' in git source '" + this.url + "': " + ex.getMessage(), ex);
		}
		if (remoteBranchExists(cache, "refs/remotes/origin/" + target)) {
			git(cache, "reset", "--hard", "origin/" + target);
		}
	}

	private String defaultBranch(Path cache) {
		String branch = gitOutput(cache, "symbolic-ref", "--short", "HEAD").trim();
		if (branch.isBlank()) {
			throw new SpecSourceException(
					"git source '" + this.url + "' has a detached HEAD in its cache; pin an explicit ref");
		}
		return branch;
	}

	private boolean remoteBranchExists(Path cache, String refName) {
		try {
			git(cache, "rev-parse", "--verify", "--quiet", refName);
			return true;
		}
		catch (SpecSourceException ex) {
			return false;
		}
	}

	private void clone(String url, Path cache) {
		try {
			runGit(List.of("git", "-c", "core.askpass=false", "clone", "--", url, cache.toString()), false);
		}
		catch (SpecSourceException ex) {
			throw new SpecSourceException("cannot clone git source '" + url + "': " + ex.getMessage(), ex);
		}
	}

	private boolean isUsableClone(Path cache) {
		return Files.isDirectory(cache) && Files.isDirectory(cache.resolve(".git"));
	}

	private String cacheKey() {
		try {
			return HexFormat.of()
				.formatHex(MessageDigest.getInstance("SHA-256").digest(this.uri.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 unavailable", ex);
		}
	}

	private static void deleteTree(Path dir) {
		if (!Files.exists(dir)) {
			return;
		}
		try (Stream<Path> stream = Files.walk(dir)) {
			stream.sorted(Comparator.reverseOrder()).forEach((path) -> {
				try {
					Files.delete(path);
				}
				catch (IOException ex) {
					throw new UncheckedIOException("cannot delete " + path, ex);
				}
			});
		}
		catch (IOException ex) {
			throw new UncheckedIOException("cannot walk " + dir, ex);
		}
	}

	private static void git(Path dir, String... args) {
		runGit(fullArgs(dir, args), false);
	}

	private static String gitOutput(Path dir, String... args) {
		return runGit(fullArgs(dir, args), true).trim();
	}

	private static List<String> fullArgs(Path dir, String... args) {
		List<String> command = new ArrayList<>(List.of("git", "-c", "core.askpass=false", "-C", dir.toString()));
		command.addAll(List.of(args));
		return command;
	}

	// The output rides files, not pipes: a git process stalled with a pipe open would
	// block a reader forever, and the timeout behind it could never fire. Stderr stays a
	// separate capture from stdout — a captured run's stdout is a value, not a log.
	private static final int GIT_TIMEOUT_SECONDS = 180;

	// Package-private for the deadlock tests, which drive the runner with flooding
	// children no real git command produces.
	static String runGit(List<String> command, boolean wantStdout) {
		ProcessBuilder builder = new ProcessBuilder(command);
		builder.environment().put("GIT_TERMINAL_PROMPT", "0");
		Path stderrFile;
		try {
			stderrFile = Files.createTempFile("embabel-smith-git-stderr-", ".log");
		}
		catch (IOException ex) {
			throw new SpecSourceException("cannot capture git stderr for " + String.join(" ", command), ex);
		}
		builder.redirectError(ProcessBuilder.Redirect.to(stderrFile.toFile()));
		Path stdoutFile = null;
		try {
			if (wantStdout) {
				stdoutFile = Files.createTempFile("embabel-smith-git-stdout-", ".log");
				builder.redirectOutput(ProcessBuilder.Redirect.to(stdoutFile.toFile()));
			}
			else {
				builder.redirectOutput(ProcessBuilder.Redirect.DISCARD);
			}
			Process process = builder.start();
			if (!process.waitFor(GIT_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
				process.destroyForcibly();
				throw new SpecSourceException(
						"git " + String.join(" ", command) + " timed out after " + GIT_TIMEOUT_SECONDS + "s");
			}
			int exit = process.exitValue();
			if (exit != 0) {
				throw new SpecSourceException("git " + String.join(" ", command) + " failed (exit " + exit + "): "
						+ Files.readString(stderrFile, StandardCharsets.UTF_8).trim());
			}
			return (stdoutFile != null) ? Files.readString(stdoutFile, StandardCharsets.UTF_8) : "";
		}
		catch (IOException ex) {
			throw new SpecSourceException("cannot run git " + String.join(" ", command), ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new SpecSourceException("interrupted running git " + String.join(" ", command), ex);
		}
		finally {
			deleteQuietly(stderrFile);
			deleteQuietly(stdoutFile);
		}
	}

	private static void deleteQuietly(Path file) {
		if (file != null) {
			try {
				Files.deleteIfExists(file);
			}
			catch (IOException ignored) {
				// Best-effort cleanup of a capture file.
			}
		}
	}

}
