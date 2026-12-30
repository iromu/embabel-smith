/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.publish;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.io.SpecPaths;

public class GitPublisher implements Publisher {

	private final PublishTarget target;

	private final Path workDir;

	public GitPublisher(PublishTarget target) {
		this.target = target;
		try {
			this.workDir = Files.createTempDirectory("embabel-smith-git-publish-");
		}
		catch (IOException ex) {
			throw new UncheckedIOException("cannot create git publish work dir", ex);
		}
		try {
			clone(target.location(), target.ref(), this.workDir);
		}
		catch (UncheckedIOException ex) {
			// The caller never received the instance, so close() is unreachable — and a
			// failed clone is exactly the run that repeats. A leftover work dir is a
			// worse outcome than an aborted cleanup, so the cleanup's own failure goes
			// unsaid.
			try {
				deleteTree(this.workDir);
			}
			catch (RuntimeException cleanupFailure) {
				// best-effort cleanup of a temp directory
			}
			throw ex;
		}
	}

	@Override
	public PublishResult publish(Publishable unit, boolean overwrite, boolean push) throws IOException {
		Path unitDir = SpecPaths.resolveUnder(this.workDir, unit.name());
		if (!push) {
			// The commit this publisher makes lives only in the temporary clone that
			// close() deletes: reporting success would claim a publish the remote never
			// saw. The improve loop refuses the same condition in LoopPublishPolicy;
			// refusing here keeps every caller consistent.
			throw new IOException("cannot publish '" + unit.name() + "' to git source '" + this.target.location()
					+ "' without pushing: the commit would live only in the publisher's temporary clone and be "
					+ "deleted when the publisher closes, leaving the remote unchanged. Enable pushing, or point "
					+ "the target at a folder: source.");
		}
		if (Files.exists(unitDir) && !overwrite) {
			throw new CollisionException(
					"A published artifact named '" + unit.name() + "' already exists in git source '"
							+ this.target.location() + "'; pass --overwrite to replace it");
		}
		// The same replace-safely sequence as FolderPublisher: the new tree is fully
		// written to a staging sibling before the old one moves aside, so a failed writer
		// leaves the clone's previous state untouched.
		Path staging = this.workDir.resolve(unit.name() + ".publishing-" + UUID.randomUUID());
		Files.createDirectory(staging);
		try {
			unit.writeTo(staging);
		}
		catch (IOException | RuntimeException ex) {
			deleteQuietly(staging);
			throw ex;
		}
		Path backup = null;
		try {
			if (Files.exists(unitDir)) {
				backup = this.workDir.resolve(unit.name() + ".replaced-" + UUID.randomUUID());
				Files.move(unitDir, backup);
			}
			Files.move(staging, unitDir);
		}
		catch (IOException | RuntimeException ex) {
			deleteQuietly(staging);
			restore(backup, unitDir, ex);
			throw ex;
		}
		if (backup != null) {
			deleteQuietly(backup);
		}

		git(this.workDir, "add", "-A");
		// An overwrite of an unchanged artifact stages nothing; only commit when there is
		// something to commit.
		if (gitExitCode(this.workDir, "diff", "--cached", "--quiet") != 0) {
			git(this.workDir, "-c", "user.email=smith-builder@embabel.local", "-c", "user.name=Embabel Smith Builder",
					"commit", "-m", "embabel-smith: publish " + unit.name() + " (baseline "
							+ String.format("%.3f", unit.baselinePassRate()) + ")");
		}

		git(this.workDir, "push", "origin", "HEAD");
		// Not unitDir: that sits inside this.workDir, which close() deletes. The artifact
		// lives as a commit on the pushed ref, so the location names the repository and
		// that ref — never the spec name, which SpecSource.parse would read as a ref that
		// does not exist. The repository root at the ref is a spec library, so the
		// location resolves to the published spec as one of its members.
		return new PublishResult(sourceLocation(), true);
	}

	// The repository plus the ref the artifact was pushed to: the configured target ref,
	// or the bare repository URI when the default branch was the target.
	private String sourceLocation() {
		return (this.target.ref() != null) ? "git:" + this.target.location() + "#" + this.target.ref()
				: "git:" + this.target.location();
	}

	@Override
	public void close() {
		deleteTree(this.workDir);
	}

	private static void clone(String url, String ref, Path dest) {
		List<String> command = new ArrayList<>(List.of("git", "-c", "core.askpass=false", "clone", "--quiet"));
		if (ref != null) {
			command.add("-b");
			command.add(ref);
		}
		command.add("--");
		command.add(url);
		command.add(dest.toString());
		runGit(command);
	}

	private static void git(Path dir, String... args) {
		List<String> command = new ArrayList<>(List.of("git", "-c", "core.askpass=false", "-C", dir.toString()));
		command.addAll(List.of(args));
		runGit(command);
	}

	/**
	 * Runs a git command and returns its exit code without throwing. Used for checks like
	 * {@code diff --cached --quiet}, where a non-zero exit is an expected, non-error
	 * result.
	 * @param dir the working directory the git command runs in
	 * @param args the git subcommand and its arguments
	 * @return the process exit code
	 */
	private static int gitExitCode(Path dir, String... args) {
		List<String> command = new ArrayList<>(List.of("git", "-c", "core.askpass=false", "-C", dir.toString()));
		command.addAll(List.of(args));
		ProcessBuilder builder = new ProcessBuilder(command);
		builder.environment().put("GIT_TERMINAL_PROMPT", "0");
		builder.redirectErrorStream(true);
		try {
			Process process = builder.start();
			process.getInputStream().readAllBytes();
			return process.waitFor();
		}
		catch (IOException ex) {
			throw new UncheckedIOException("cannot run git " + String.join(" ", command), ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new UncheckedIOException("interrupted running git " + String.join(" ", command), new IOException(ex));
		}
	}

	private static void runGit(List<String> command) {
		ProcessBuilder builder = new ProcessBuilder(command);
		builder.environment().put("GIT_TERMINAL_PROMPT", "0");
		builder.redirectErrorStream(true);
		try {
			Process process = builder.start();
			String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
			int exit = process.waitFor();
			if (exit != 0) {
				throw new UncheckedIOException(
						new IOException("git " + String.join(" ", command) + " failed (exit " + exit + "): " + output));
			}
		}
		catch (IOException ex) {
			throw new UncheckedIOException("cannot run git " + String.join(" ", command), ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new UncheckedIOException("interrupted running git " + String.join(" ", command), new IOException(ex));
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

	private static void deleteQuietly(Path dir) {
		if (!Files.exists(dir)) {
			return;
		}
		try (Stream<Path> stream = Files.walk(dir)) {
			stream.sorted(Comparator.reverseOrder()).forEach((path) -> {
				try {
					Files.delete(path);
				}
				catch (IOException ignored) {
					// Best-effort cleanup of a staging or backup sibling.
				}
			});
		}
		catch (IOException ignored) {
			// Best-effort cleanup of a staging or backup sibling.
		}
	}

	private static void restore(Path backup, Path unitDir, Exception original) {
		if (backup == null) {
			return;
		}
		try {
			Files.move(backup, unitDir);
		}
		catch (IOException | RuntimeException restoreFailure) {
			original.addSuppressed(restoreFailure);
		}
	}

}
