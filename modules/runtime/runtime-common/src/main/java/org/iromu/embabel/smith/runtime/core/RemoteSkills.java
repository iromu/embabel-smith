/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// The two locations the runtime fetches rather than reads: a git repository over http(s),
// and a skills-lock.json naming the commit each skill is pinned to. Both land as a folder
// the scan reads like any other.
final class RemoteSkills {

	private static final Path CACHE_ROOT = Path.of(System.getProperty("java.io.tmpdir"), "embabel-smith-skills");

	private static final String GITHUB = "https://github.com/";

	private static final String TREE_MARKER = "/tree/";

	private RemoteSkills() {
	}

	static boolean isRemote(String place) {
		return place.startsWith("http://") || place.startsWith("https://");
	}

	/**
	 * Clones the repository the location names and returns the folder to scan. The clone
	 * is fresh on every scan — a branch head moves, and a shallow clone of a skills
	 * repository is cheap — so it lands in its own temp directory rather than a shared
	 * cache.
	 * @param place the http(s) location, a GitHub tree URL or a plain repository URL
	 * @param notes the report lines the outcome adds to
	 * @return the folder to scan, or null where the fetch failed or named no folder
	 */
	static Path remoteFolderOf(String place, List<String> notes) {
		GitTree tree = GitTree.of(place);
		Path dir = null;
		try {
			dir = Files.createTempDirectory("embabel-smith-skills-");
			cloneInto(tree.url(), tree.ref(), dir);
		}
		catch (IOException | IllegalStateException ex) {
			notes.add("runtime skills: " + place + " could not be fetched: " + ex.getMessage());
			deleteTree(dir);
			return null;
		}
		Path folder = tree.subpath().isEmpty() ? dir : dir.resolve(tree.subpath());
		if (!Files.isDirectory(folder)) {
			notes.add("runtime skills: " + place + " carries no folder to scan");
			deleteTree(dir);
			return null;
		}
		// The clone backs the reference's lazily-read resources and scripts for every
		// agent's life: StagedDirs owns the directory until the exit.
		StagedDirs.track(dir);
		return folder;
	}

	/**
	 * Reads the lock, fetches every skill it names at its pinned commit and assembles
	 * them into one folder. The assembly is reused while the lock's bytes are unchanged.
	 * @param place a filesystem or {@code file://} location of the lock file
	 * @param notes the report lines the outcome adds to
	 * @return the assembled folder, or null where the lock names nothing readable
	 */
	static Path lockFolderOf(String place, List<String> notes) {
		Path lockFile = lockFileOf(place, notes);
		if (lockFile == null) {
			return null;
		}
		Map<String, LockedSkill> locked;
		try {
			locked = readLock(lockFile);
		}
		catch (IOException ex) {
			notes.add("runtime skills: " + place + " could not be read as a lock: " + ex.getMessage());
			return null;
		}
		if (locked.isEmpty()) {
			return null;
		}
		Path cache = null;
		try {
			cache = CACHE_ROOT.resolve("lock-" + hashOf(lockFile));
			Path assembled = cache.resolve("skills");
			// Only the marker proves the assembly is whole: a partial one must not be
			// reused.
			if (Files.isRegularFile(cache.resolve("complete"))) {
				return assembled;
			}
			deleteTree(cache);
			Files.createDirectories(assembled);
			Path repos = cache.resolve("repos");
			for (Map.Entry<String, LockedSkill> entry : locked.entrySet()) {
				carrySkill(entry.getValue(), entry.getKey(), repos, assembled, notes);
			}
			Files.createFile(cache.resolve("complete"));
			return assembled;
		}
		catch (IOException | IllegalStateException ex) {
			// A failed assembly is deleted with the cache, so the next run rebuilds it.
			deleteTree(cache);
			notes.add("runtime skills: " + place + " could not be fetched: " + ex.getMessage());
			return null;
		}
	}

	/**
	 * The lock file a location names, or null where it is not a readable file — a lock
	 * that names no file carries nothing, as a missing folder does.
	 */
	private static Path lockFileOf(String place, List<String> notes) {
		Path lockFile = place.startsWith("file://") ? RuntimeSkills.unwrapFile(place, notes) : Path.of(place);
		if (lockFile == null || !Files.isRegularFile(lockFile)) {
			return null;
		}
		return lockFile;
	}

	/**
	 * The skills a lock file pins, in the order it names them.
	 * @param lockFile the lock to read
	 * @return one entry per skill the lock lists
	 * @throws IOException where the file is not readable JSON
	 */
	static Map<String, LockedSkill> readLock(Path lockFile) throws IOException {
		JsonNode skills = new ObjectMapper().readTree(Files.readString(lockFile)).path("skills");
		Map<String, LockedSkill> locked = new LinkedHashMap<>();
		for (String name : skills.propertyNames()) {
			JsonNode entry = skills.path(name);
			locked.put(name, new LockedSkill(entry.path("source").asText(""), entry.path("commit").asText(""),
					entry.path("skillPath").asText("")));
		}
		return Collections.unmodifiableMap(locked);
	}

	private static void carrySkill(LockedSkill skill, String name, Path repos, Path assembled, List<String> notes)
			throws IOException {
		if (skill.source().isBlank() || skill.commit().isBlank() || skill.skillPath().isBlank()) {
			notes.add("runtime skills: lock entry '" + name + "' is incomplete, so it is not carried");
			return;
		}
		Path repo = repoAt(GITHUB + skill.source() + ".git", skill.commit(), skill.source(), repos);
		Path skillFolder = skill.skillPath().contains("/")
				? repo.resolve(skill.skillPath().substring(0, skill.skillPath().lastIndexOf('/'))) : repo;
		copyTree(skillFolder, assembled.resolve(name));
	}

	/**
	 * The clone of one repository at one commit. A pinned commit never moves, so a cache
	 * directory that already holds it is reused as it is.
	 */
	private static Path repoAt(String url, String commit, String source, Path repos) {
		Path dir = repos.resolve(source.replace('/', '-') + "@" + commit.substring(0, Math.min(12, commit.length())));
		if (Files.isDirectory(dir.resolve(".git"))) {
			String head = run(List.of("git", "-C", dir.toString(), "rev-parse", "HEAD"), "git rev-parse failed");
			if (head.equals(commit)) {
				return dir;
			}
		}
		deleteTree(dir);
		fetchAtCommit(url, commit, dir);
		return dir;
	}

	/**
	 * Clones a repository shallowly at the branch the location names, when it names one.
	 * @param url the repository to clone
	 * @param ref the branch to clone, null for the repository's default
	 * @param dir the directory to clone into
	 */
	static void cloneInto(String url, String ref, Path dir) {
		List<String> command = new ArrayList<>(List.of("git", "-c", "core.askpass=false", "clone", "--depth", "1"));
		if (ref != null && !ref.isBlank()) {
			command.addAll(List.of("--branch", ref));
		}
		command.addAll(List.of(url, dir.toString()));
		run(command, "git clone failed for " + url);
	}

	/**
	 * A pinned commit is not a branch, so a clone cannot name it: the repository is
	 * initialised, the one commit fetched shallowly and checked out.
	 * @param url the repository to fetch from
	 * @param commit the commit to pin the clone to
	 * @param dir the directory to build the clone in
	 */
	static void fetchAtCommit(String url, String commit, Path dir) {
		run(List.of("git", "init", dir.toString()), "git init failed");
		run(List.of("git", "-C", dir.toString(), "remote", "add", "origin", url), "git remote add failed");
		run(List.of("git", "-C", dir.toString(), "fetch", "--depth", "1", "origin", commit),
				"git fetch of " + commit + " failed");
		run(List.of("git", "-C", dir.toString(), "checkout", "--quiet", "FETCH_HEAD"), "git checkout failed");
	}

	private static String hashOf(Path file) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file));
			return HexFormat.of().formatHex(digest).substring(0, 16);
		}
		catch (IOException | NoSuchAlgorithmException ex) {
			throw new IllegalStateException("the lock could not be hashed: " + ex.getMessage(), ex);
		}
	}

	private static void copyTree(Path from, Path to) throws IOException {
		try (Stream<Path> walk = Files.walk(from)) {
			for (Path path : walk.toList()) {
				Path target = to.resolve(from.relativize(path).toString());
				if (Files.isDirectory(path)) {
					Files.createDirectories(target);
				}
				else {
					Files.createDirectories(target.getParent());
					Files.copy(path, target, StandardCopyOption.REPLACE_EXISTING);
				}
			}
		}
	}

	/**
	 * A cache directory that cannot be cleared is worse than one that cannot be cleared
	 * quietly, so every failure is ignored — the rebuild overwrites what it can.
	 */
	private static void deleteTree(Path dir) {
		if (dir == null || !Files.exists(dir)) {
			return;
		}
		try (Stream<Path> walk = Files.walk(dir)) {
			walk.sorted(Comparator.reverseOrder()).forEach((path) -> {
				try {
					Files.delete(path);
				}
				catch (IOException ignored) {
					// best-effort cleanup of a cache directory
				}
			});
		}
		catch (IOException ignored) {
			// best-effort cleanup of a cache directory
		}
	}

	private static String run(List<String> command, String failure) {
		try {
			ProcessBuilder pb = new ProcessBuilder(command);
			pb.environment().put("GIT_TERMINAL_PROMPT", "0");
			// The output rides a file, not a pipe: a git process stalled with the pipe
			// open would block a reader forever, and the timeout could never fire.
			Path log = Files.createTempFile("embabel-smith-skills-git-", ".log");
			try {
				pb.redirectErrorStream(true);
				pb.redirectOutput(ProcessBuilder.Redirect.to(log.toFile()));
				Process process = pb.start();
				if (!process.waitFor(180, TimeUnit.SECONDS)) {
					process.destroyForcibly();
					throw new IllegalStateException(failure + ": timed out");
				}
				String output = Files.readString(log);
				if (process.exitValue() != 0) {
					throw new IllegalStateException(failure + ": " + output.trim());
				}
				return output.trim();
			}
			finally {
				Files.deleteIfExists(log);
			}
		}
		catch (IOException ex) {
			throw new IllegalStateException(failure + ": " + ex.getMessage(), ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(failure + ": interrupted", ex);
		}
	}

	/**
	 * A location split into what git clones and what the scan reads: {@code
	 * https://github.com/<owner>/<repo>/tree/<ref>/<path>} clones {@code
	 * https://github.com/<owner>/<repo>} at {@code <ref>} and scans {@code <path>}; any
	 * other http(s) location clones whole and scans its root.
	 */
	record GitTree(String url, String ref, String subpath) {

		static GitTree of(String place) {
			if (!place.startsWith(GITHUB)) {
				return new GitTree(place, null, "");
			}
			String rest = place.substring(GITHUB.length());
			int tree = rest.indexOf(TREE_MARKER);
			if (tree < 0) {
				return new GitTree(place, null, "");
			}
			String after = rest.substring(tree + TREE_MARKER.length());
			int slash = after.indexOf('/');
			return new GitTree(GITHUB + rest.substring(0, tree), (slash < 0) ? after : after.substring(0, slash),
					(slash < 0) ? "" : after.substring(slash + 1));
		}
	}

	/**
	 * One skill as a lock file names it.
	 *
	 * @param source the {@code <owner>/<repo>} the skill lives in
	 * @param commit the commit the skill is pinned to
	 * @param skillPath the path of the skill's {@code SKILL.md} within the repository
	 */
	record LockedSkill(String source, String commit, String skillPath) {
	}

}
