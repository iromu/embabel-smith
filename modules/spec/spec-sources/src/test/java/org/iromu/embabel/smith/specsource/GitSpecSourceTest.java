/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specsource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Resolves against a {@code git init --bare} repository built in {@code setUp} and a
 * {@code cache} directory under the temp root, so no case touches the network or a model.
 */
class GitSpecSourceTest {

	@TempDir
	Path temp;

	private Path bare;

	private Path work;

	private Path cacheRoot;

	private final AgentSpecWriter writer = new AgentSpecWriter();

	@BeforeEach
	void setUp() {
		bare = temp.resolve("remote.git");
		run("git", "init", "--bare", "-b", "main", bare.toString());
		work = temp.resolve("work");
		run("git", "init", "-b", "main", work.toString());
		run("git", "-C", work.toString(), "remote", "add", "origin", bare.toString());
		cacheRoot = temp.resolve("cache");
	}

	@Test
	void firstResolutionClonesAndDiscoversSpecs() throws IOException {
		pushSpec("explainer", SampleAgentSpecs.explainer());

		ResolvedSpecSource resolved = source("main").resolve();

		assertThat(resolved.specs()).hasSize(1);
		assertThat(resolved.specs().get(0).name()).isEqualTo("explainer");
		assertThat(resolved.origin().root()).isEqualTo(cacheRoot.resolve(cacheKeyOf("git:" + bare + "#main")));
		assertThat(Files.isRegularFile(resolved.origin().root().resolve("explainer").resolve("manifest.yml"))).isTrue();
		assertThat(resolved.warnings()).isEmpty();
	}

	@Test
	void reResolutionFetchesInsteadOfRecloning() throws IOException {
		pushSpec("explainer", SampleAgentSpecs.explainer());
		ResolvedSpecSource first = source("main").resolve();
		// an untracked marker survives a fetch; a fresh clone into this directory would
		// not
		Files.writeString(first.origin().root().resolve("marker.txt"), "keep");

		pushSpec("trivial", SampleAgentSpecs.singleStep());
		ResolvedSpecSource second = source("main").resolve();

		assertThat(second.specs()).extracting(ResolvedSpec::name).containsExactlyInAnyOrder("explainer", "trivial");
		assertThat(Files.exists(second.origin().root().resolve("marker.txt"))).isTrue();
	}

	@Test
	void pinnedShaIsImmutableWhenTheRepoGainsCommits() throws IOException {
		pushSpec("explainer", SampleAgentSpecs.explainer());
		String sha = run("git", "-C", work.toString(), "rev-parse", "main").trim();

		ResolvedSpecSource first = source(sha).resolve();
		pushSpec("trivial", SampleAgentSpecs.singleStep());
		ResolvedSpecSource second = source(sha).resolve();

		assertThat(second.specs()).extracting(ResolvedSpec::name).containsExactly("explainer");
		assertThat(second.specs().get(0).contentHash()).isEqualTo(first.specs().get(0).contentHash());
	}

	@Test
	void pinnedTagIsStableWhenTheBranchAdvances() throws IOException {
		pushSpec("explainer", SampleAgentSpecs.explainer());
		run("git", "-C", work.toString(), "tag", "v1");
		run("git", "-C", work.toString(), "push", "origin", "v1");

		ResolvedSpecSource atTag = source("v1").resolve();
		pushSpec("trivial", SampleAgentSpecs.singleStep());
		ResolvedSpecSource reResolved = source("v1").resolve();

		assertThat(atTag.specs()).extracting(ResolvedSpec::name).containsExactly("explainer");
		assertThat(reResolved.specs()).extracting(ResolvedSpec::name).containsExactly("explainer");
	}

	@Test
	void unpinnedSourceFollowsTheDefaultBranchTip() throws IOException {
		pushSpec("explainer", SampleAgentSpecs.explainer());
		ResolvedSpecSource first = source(null).resolve();
		assertThat(first.specs()).extracting(ResolvedSpec::name).containsExactly("explainer");

		pushSpec("trivial", SampleAgentSpecs.singleStep());
		ResolvedSpecSource second = source(null).resolve();

		assertThat(second.specs()).extracting(ResolvedSpec::name).containsExactlyInAnyOrder("explainer", "trivial");
	}

	@Test
	void unknownRefFailsNamingTheMissingRef() throws IOException {
		pushSpec("explainer", SampleAgentSpecs.explainer());

		assertThatThrownBy(() -> source("no-such-ref").resolve()).isInstanceOf(SpecSourceException.class)
			.hasMessageContaining("no-such-ref");
	}

	@Test
	void unreachableRemoteFailsNamingTheUrl() {
		Path missing = temp.resolve("does-not-exist.git");

		assertThatThrownBy(() -> sourceAt(missing.toString(), "main").resolve()).isInstanceOf(SpecSourceException.class)
			.hasMessageContaining(missing.toString());
	}

	@Test
	void nonGitDirectoryFails() throws IOException {
		Path plain = temp.resolve("plain");
		Files.createDirectories(plain);
		Files.writeString(plain.resolve("README.md"), "not a repo");

		assertThatThrownBy(() -> sourceAt(plain.toString(), "main").resolve()).isInstanceOf(SpecSourceException.class)
			.hasMessageContaining(plain.toString());
	}

	@Test
	void corruptCacheIsReplacedByAFreshClone() throws IOException {
		pushSpec("explainer", SampleAgentSpecs.explainer());
		ResolvedSpecSource first = source("main").resolve();
		Path cache = first.origin().root();
		deleteTree(cache.resolve(".git"));

		ResolvedSpecSource second = source("main").resolve();

		assertThat(second.specs()).extracting(ResolvedSpec::name).containsExactly("explainer");
		assertThat(Files.isRegularFile(cache.resolve("explainer").resolve("manifest.yml"))).isTrue();
	}

	@Test
	void defaultsItsCacheRootUnderTheUsersHome() {
		assertThat(GitSpecSource.defaultCacheRoot())
			.isEqualTo(Path.of(System.getProperty("user.home"), ".embabel-smith", "spec-sources"));
		assertThat(new GitSpecSource("git:example", "example", null).cacheRoot())
			.isEqualTo(GitSpecSource.defaultCacheRoot());
	}

	@Timeout(value = 30, unit = TimeUnit.SECONDS)
	@Test
	void aFloodedStdoutUnderTheIgnoreShapeDoesNotDeadlock() {
		// A child writing past the pipe buffer while its stdout is ignored: the old shape
		// drained stderr first, so a child blocked on the unread stdout pipe stalled the
		// reader forever and the resolve path never returned.
		String out = GitSpecSource.runGit(List.of("sh", "-c", "yes x | head -c 200000"), false);

		assertThat(out).isEmpty();
	}

	@Timeout(value = 30, unit = TimeUnit.SECONDS)
	@Test
	void aFloodedStderrUnderTheCaptureShapeDoesNotDeadlock() {
		// The mirror shape: a child flooding stderr while its stdout stays open stalled
		// the old shape's stdout drain before stderr was ever touched.
		String out = GitSpecSource.runGit(List.of("sh", "-c", "yes x | head -c 200000 >&2; echo captured"), true);

		assertThat(out.trim()).isEqualTo("captured");
	}

	// --- helpers --------------------------------------------------------------

	private GitSpecSource source(String ref) {
		return sourceAt(bare.toString(), ref);
	}

	private GitSpecSource sourceAt(String url, String ref) {
		return new GitSpecSource("git:" + url + (ref == null ? "" : "#" + ref), url, ref, cacheRoot);
	}

	private void pushSpec(String dirName, AgentSpec spec) throws IOException {
		writer.write(spec, work.resolve(dirName));
		run("git", "-C", work.toString(), "add", "-A");
		run("git", "-C", work.toString(), "-c", "user.email=test@example.com", "-c", "user.name=test", "commit", "-m",
				"add " + dirName);
		run("git", "-C", work.toString(), "push", "origin", "main");
	}

	private static String cacheKeyOf(String uri) {
		// mirrors GitSpecSource's cache layout: sha-256 hex of the full source URI
		try {
			return java.util.HexFormat.of()
				.formatHex(java.security.MessageDigest.getInstance("SHA-256")
					.digest(uri.getBytes(StandardCharsets.UTF_8)));
		}
		catch (java.security.NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void deleteTree(Path dir) throws IOException {
		if (!Files.exists(dir)) {
			return;
		}
		try (Stream<Path> stream = Files.walk(dir)) {
			stream.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
				try {
					Files.delete(path);
				}
				catch (IOException e) {
					throw new RuntimeException(e);
				}
			});
		}
	}

	private static String run(String... command) {
		try {
			Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
			String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
			int exit = process.waitFor();
			assertThat(exit).as("command %s failed: %s", String.join(" ", command), output).isEqualTo(0);
			return output;
		}
		catch (IOException | InterruptedException e) {
			throw new AssertionError(e);
		}
	}

}
