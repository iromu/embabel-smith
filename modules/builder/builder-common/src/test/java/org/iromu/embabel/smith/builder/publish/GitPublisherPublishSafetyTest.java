/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.publish;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleStamper;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.iromu.embabel.smith.specsource.GitSpecSource;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// BH-17: the reported location keeps the target ref, so SpecSource.parse reads a ref that
// exists and the location resolves to the published spec. BH-18: a git publish without
// push is refused instead of reporting a success the remote never saw. BH-09: a failed
// git writer never reaches the remote.
class GitPublisherPublishSafetyTest {

	private final AgentSpec spec = SampleAgentSpecs.explainer();

	private final LifecycleMetadata lifecycle = new LifecycleStamper().stamp(this.spec, 1.0);

	@Test
	void theReportedLocationKeepsTheTargetRefAndResolvesToTheSpec(@TempDir Path tmp) throws Exception {
		Path bare = seedBareRepo(tmp, "specs", "main");
		try (GitPublisher publisher = new GitPublisher(PublishTarget.parse("git:" + bare + "#main"))) {
			PublishResult result = publisher.publish(this.spec, this.lifecycle, false, true);

			assertThat(result.pushed()).isTrue();
			assertThat(result.location()).isEqualTo("git:" + bare + "#main");

			SpecSource parsed = SpecSource.parse(result.location());
			assertThat(parsed).isInstanceOf(GitSpecSource.class);
			GitSpecSource parsedGit = (GitSpecSource) parsed;
			assertThat(parsedGit.url()).isEqualTo(bare.toString());
			assertThat(parsedGit.ref()).isEqualTo("main");

			// The old format put the spec name in the ref slot — a ref that does not
			// exist, so the location could not be resolved. Resolving the reported
			// location now finds the published spec as a validated member of the
			// repository's spec library at that ref.
			Files.createDirectories(tmp.resolve("cache"));
			GitSpecSource resolver = new GitSpecSource(result.location(), parsedGit.url(), parsedGit.ref(),
					tmp.resolve("cache"));
			ResolvedSpecSource resolved = resolver.resolve();
			assertThat(resolved.specs()).anySatisfy((ResolvedSpec spec) -> {
				assertThat(spec.name()).isEqualTo("explainer");
				assertThat(spec.validationOk()).isTrue();
				assertThat(spec.root().resolve("manifest.yml")).isRegularFile();
			});
		}
	}

	@Test
	void withoutATargetRefTheLocationNamesTheRepositoryAndStillResolves(@TempDir Path tmp) throws Exception {
		Path bare = seedBareRepo(tmp, "default-branch", "main");
		try (GitPublisher publisher = new GitPublisher(PublishTarget.parse("git:" + bare))) {
			PublishResult result = publisher.publish(this.spec, this.lifecycle, false, true);

			assertThat(result.location()).isEqualTo("git:" + bare);
			SpecSource parsed = SpecSource.parse(result.location());
			assertThat(parsed).isInstanceOf(GitSpecSource.class);
			assertThat(((GitSpecSource) parsed).ref()).isNull();

			Files.createDirectories(tmp.resolve("cache"));
			GitSpecSource resolver = new GitSpecSource(result.location(), bare.toString(), null, tmp.resolve("cache"));
			ResolvedSpecSource resolved = resolver.resolve();
			assertThat(resolved.specs()).anySatisfy((ResolvedSpec spec) -> {
				assertThat(spec.name()).isEqualTo("explainer");
			});
		}
	}

	@Test
	void noPushIsRefusedAndTheRemoteKeepsNoArtifact(@TempDir Path tmp) throws Exception {
		Path bare = seedBareRepo(tmp, "nopush", "main");
		GitPublisher publisher = new GitPublisher(PublishTarget.parse("git:" + bare));
		try {
			assertThatThrownBy(() -> publisher.publish(this.spec, this.lifecycle, false, false))
				.isInstanceOf(IOException.class)
				.hasMessageContaining("push");
		}
		finally {
			publisher.close();
		}

		// Cloning the remote after close(): the refused publish left nothing behind — no
		// false success with a discarded artifact.
		Path verify = tmp.resolve("verify");
		runGit("clone", "--quiet", bare.toString(), verify.toString());
		assertThat(verify.resolve("explainer")).doesNotExist();
		assertThat(runGit("-C", verify.toString(), "log", "-1", "--pretty=%s")).isEqualTo("seed");
	}

	@Test
	void aFailedGitWriterNeverReachesTheRemote(@TempDir Path tmp) throws Exception {
		Path bare = seedBareRepo(tmp, "gitfail", "main");
		try (GitPublisher publisher = new GitPublisher(PublishTarget.parse("git:" + bare))) {
			assertThat(publisher.publish(this.spec, this.lifecycle, false, true).pushed()).isTrue();

			assertThatThrownBy(() -> publisher.publish(new FailingSpec("explainer"), true, true))
				.isInstanceOf(IOException.class)
				.hasMessageContaining("writer failed after writing");
		}

		Path verify = tmp.resolve("verify");
		runGit("clone", "--quiet", bare.toString(), verify.toString());
		assertThat(verify.resolve("explainer").resolve("manifest.yml")).isRegularFile();
		assertThat(verify.resolve("explainer").resolve("partial.txt")).doesNotExist();
		assertThat(runGit("-C", verify.toString(), "rev-list", "--count", "HEAD")).isEqualTo("2");
	}

	private record FailingSpec(String name) implements Publishable {

		@Override
		public double baselinePassRate() {
			return 0.5;
		}

		@Override
		public void writeTo(Path directory) throws IOException {
			Files.writeString(directory.resolve("partial.txt"), "half-written");
			throw new IOException("writer failed after writing");
		}

	}

	/**
	 * A bare repository on {@code branch} holding one seed commit, so clones and
	 * {@code -b <branch>} checkouts have something real to attach to.
	 */
	private static Path seedBareRepo(Path tmp, String name, String branch) throws Exception {
		Path bare = tmp.resolve(name + ".git");
		runGit("init", "--bare", "--quiet", bare.toString());
		runGit("-C", bare.toString(), "symbolic-ref", "HEAD", "refs/heads/" + branch);
		Path seed = tmp.resolve(name + "-seed");
		runGit("init", "--quiet", seed.toString());
		runGit("-C", seed.toString(), "checkout", "--quiet", "-b", branch);
		Files.writeString(seed.resolve("README.md"), "seed\n");
		runGit("-C", seed.toString(), "add", "-A");
		runGit("-C", seed.toString(), "-c", "user.email=smith-test@embabel.local", "-c", "user.name=Smith Test",
				"commit", "--quiet", "-m", "seed");
		runGit("-C", seed.toString(), "remote", "add", "origin", bare.toString());
		runGit("-C", seed.toString(), "push", "--quiet", "origin", branch);
		return bare;
	}

	private static String runGit(String... args) {
		List<String> command = new ArrayList<>(List.of("git", "-c", "core.askpass=false"));
		command.addAll(List.of(args));
		try {
			Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
			String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
			int exit = process.waitFor();
			if (exit != 0) {
				throw new IllegalStateException("git " + String.join(" ", args) + " failed: " + out);
			}
			return out.trim();
		}
		catch (IOException e) {
			throw new IllegalStateException(e);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

}
