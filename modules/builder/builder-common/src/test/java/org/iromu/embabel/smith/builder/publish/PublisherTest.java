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
import java.util.List;

import org.iromu.embabel.smith.builder.BuildResult;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleStamper;
import org.iromu.embabel.smith.builder.skill.EvalSuite;
import org.iromu.embabel.smith.builder.skill.Skill;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PublisherTest {

	private static final String SKILL_NAME = "cold-store-goods-receipt";

	private final AgentSpec spec = SampleAgentSpecs.explainer();

	private final LifecycleMetadata lifecycle = new LifecycleStamper().stamp(spec, 1.0);

	private final SkillPublishable skill = skillPublishable(
			"Handle chilled goods receipts and reject a temperature" + " breach.",
			"Read the carrier temperature record.");

	@Test
	void folderPublishWritesTheSpecAndSidecar(@TempDir Path library) throws Exception {
		FolderPublisher publisher = new FolderPublisher(PublishTarget.parse("folder:" + library));

		PublishResult result = publisher.publish(spec, lifecycle, false, false);

		assertThat(result.location()).isEqualTo(library.resolve("explainer").toString());
		assertThat(Path.of(result.location()).resolve("manifest.yml")).isRegularFile();
		assertThat(Path.of(result.location()).resolve("lifecycle.yml")).isRegularFile();
		assertThat(result.pushed()).isFalse();
	}

	@Test
	void aFolderCollisionBlocksUnlessOverwrite(@TempDir Path library) throws Exception {
		FolderPublisher publisher = new FolderPublisher(PublishTarget.parse("folder:" + library));
		publisher.publish(spec, lifecycle, false, false);

		assertThatThrownBy(() -> publisher.publish(spec, lifecycle, false, false))
			.isInstanceOf(CollisionException.class)
			.hasMessageContaining("explainer");

		PublishResult replaced = publisher.publish(spec, lifecycle, true, false);
		assertThat(Path.of(replaced.location()).resolve("manifest.yml")).isRegularFile();
	}

	@Test
	void folderPublishRefusesAUnitNameThatWouldEscapeTheDestination(@TempDir Path library) throws Exception {
		FolderPublisher publisher = new FolderPublisher(PublishTarget.parse("folder:" + library));
		AgentSpec escaping = new AgentSpec(new AgentSpecManifest("../../evil", "1.0.0"), this.spec.goal(),
				this.spec.steps(), this.spec.types());

		assertThatThrownBy(() -> publisher.publish(escaping, this.lifecycle, false, false))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("../../evil");

		try (var entries = Files.list(library)) {
			assertThat(entries.toList()).isEmpty();
		}
	}

	@Test
	void gitPublishCommitsAndPushesIntoALocalRepo(@TempDir Path tmp) throws Exception {
		Path bare = tmp.resolve("repo.git");
		runGit("init", "--bare", bare.toString());

		GitPublisher publisher = new GitPublisher(PublishTarget.parse("git:" + bare));
		try {
			// Pushing is the publish: a commit left in the working tree dies with the
			// publisher's clone, so the first publish goes to the remote.
			PublishResult local = publisher.publish(spec, lifecycle, false, true);
			assertThat(local.pushed()).isTrue();

			// A same-named spec now exists in the working tree → collision without
			// overwrite.
			assertThatThrownBy(() -> publisher.publish(spec, lifecycle, false, true))
				.isInstanceOf(CollisionException.class);

			// Overwrite + push: the new commit lands in the bare repository.
			PublishResult pushed = publisher.publish(spec, lifecycle, true, true);
			assertThat(pushed.pushed()).isTrue();

			Path verify = tmp.resolve("verify");
			runGit("clone", "--quiet", bare.toString(), verify.toString());
			assertThat(verify.resolve("explainer").resolve("manifest.yml")).isRegularFile();
			assertThat(verify.resolve("explainer").resolve("lifecycle.yml")).isRegularFile();

			// The commit message names the spec and its baseline score (design D3).
			assertThat(runGit("-C", verify.toString(), "log", "-1", "--pretty=%s"))
				.isEqualTo("embabel-smith: publish " + spec.name() + " (baseline 1.000)");

			// The reported location names the source and the ref it pushed to, never the
			// spec name, which a source parser would read as a ref that does not exist.
			assertThat(pushed.location()).isEqualTo("git:" + bare);

			// And that is what a reader is shown: the build report prints the location it
			// was given, so a git build's `published:` line names the git source.
			assertThat(BuildResult.built(spec.name(), 1.0, null, this.lifecycle, pushed).report())
				.contains("published:   git:" + bare + " (pushed)");
		}
		finally {
			publisher.close();
		}
	}

	@Test
	void aSkillPublishedToGitLandsInACommitThatOutlivesThePublisher(@TempDir Path tmp) throws Exception {
		Path bare = tmp.resolve("skill-repo.git");
		runGit("init", "--bare", bare.toString());

		GitPublisher publisher = new GitPublisher(PublishTarget.parse("git:" + bare));
		PublishResult result;
		try {
			// Push so the commit reaches the bare repository — a default publish commits
			// only in the working tree, which close() then deletes.
			result = publisher.publish(this.skill, false, true);
			assertThat(result.pushed()).isTrue();
		}
		finally {
			publisher.close();
		}

		// Read back from a fresh clone: the commit, not the publisher's copy of it.
		Path verify = tmp.resolve("verify");
		runGit("clone", "--quiet", bare.toString(), verify.toString());
		assertThat(verify.resolve(SKILL_NAME).resolve("SKILL.md")).isRegularFile();
		assertThat(verify.resolve(SKILL_NAME).resolve("evals.json")).isRegularFile();
		assertThat(verify.resolve(SKILL_NAME).resolve("lifecycle.yml")).isRegularFile();
		assertThat(runGit("-C", verify.toString(), "log", "-1", "--pretty=%s"))
			.isEqualTo("embabel-smith: publish " + SKILL_NAME + " (baseline 0.750)");

		// Asserted after close(): the report is read once the tree it used to point into
		// is gone. The local bare repository is itself under a temp dir, so the check is
		// that the location names the source rather than the working tree, and that the
		// string resolves to nothing on disk.
		assertThat(result.location()).isEqualTo("git:" + bare);
		assertThat(result.location()).doesNotContain("embabel-smith-git-publish-");
		assertThat(Path.of(result.location())).doesNotExist();
	}

	@Test
	void aSkillCollidesInAGitSourceAndOverwriteReplacesTheDirectory(@TempDir Path tmp) throws Exception {
		Path bare = tmp.resolve("skill-repo.git");
		runGit("init", "--bare", bare.toString());

		GitPublisher publisher = new GitPublisher(PublishTarget.parse("git:" + bare));
		try {
			publisher.publish(this.skill, false, true);

			assertThatThrownBy(() -> publisher.publish(this.skill, false, true)).isInstanceOf(CollisionException.class)
				.hasMessageContaining(SKILL_NAME)
				.hasMessageContaining("--overwrite");

			publisher.publish(skillPublishable("A revised description of the same skill.", "Only the new step."), true,
					true);

			Path verify = tmp.resolve("verify");
			runGit("clone", "--quiet", bare.toString(), verify.toString());
			String skillMd = Files.readString(verify.resolve(SKILL_NAME).resolve("SKILL.md"));
			assertThat(skillMd).contains("A revised description of the same skill.")
				.doesNotContain("Read the carrier temperature record");
		}
		finally {
			publisher.close();
		}
	}

	@Test
	void aGitSourceKeepsEveryPublishOfOneNameAsACommit(@TempDir Path tmp) throws Exception {
		Path bare = tmp.resolve("versions.git");
		runGit("init", "--bare", bare.toString());

		GitPublisher publisher = new GitPublisher(PublishTarget.parse("git:" + bare));
		try {
			publisher.publish(this.skill, false, true);
			publisher.publish(skillPublishable("A revised description of the same skill.", "Only the new step."), true,
					true);
		}
		finally {
			publisher.close();
		}

		Path verify = tmp.resolve("verify");
		runGit("clone", "--quiet", bare.toString(), verify.toString());
		assertThat(runGit("-C", verify.toString(), "rev-list", "--count", "HEAD")).isEqualTo("2");

		// The working copy holds the second publish.
		assertThat(Files.readString(verify.resolve(SKILL_NAME).resolve("SKILL.md")))
			.contains("A revised description of the same skill.");

		// The first publish is read out of the repository's history, not a working tree.
		assertThat(runGit("-C", verify.toString(), "show", "HEAD~1:" + SKILL_NAME + "/SKILL.md"))
			.contains("Handle chilled goods receipts")
			.contains("Read the carrier temperature record")
			.doesNotContain("A revised description of the same skill.");
	}

	@Test
	void gitPublishRefusesAUnitNameThatWouldEscapeTheClone(@TempDir Path tmp) throws Exception {
		Path bare = tmp.resolve("repo.git");
		runGit("init", "--bare", bare.toString());

		GitPublisher publisher = new GitPublisher(PublishTarget.parse("git:" + bare));
		try {
			AgentSpec escaping = new AgentSpec(new AgentSpecManifest("../evil", "1.0.0"), this.spec.goal(),
					this.spec.steps(), this.spec.types());

			assertThatThrownBy(() -> publisher.publish(escaping, this.lifecycle, false, false))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("../evil");
		}
		finally {
			publisher.close();
		}
	}

	@Test
	void aFailedCloneLeavesNoWorkDirBehind() {
		long workDirsBefore = countGitPublishWorkDirs();

		// A path that cannot resolve: the clone fails at once, without a prompt.
		assertThatThrownBy(() -> new GitPublisher(PublishTarget.parse("git:/nonexistent-smith-repo")))
			.isInstanceOf(UncheckedIOException.class);

		assertThat(countGitPublishWorkDirs()).isEqualTo(workDirsBefore);
	}

	private static long countGitPublishWorkDirs() {
		try (var workDirs = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
			return workDirs.map((path) -> path.getFileName().toString())
				.filter((name) -> name.startsWith("embabel-smith-git-publish-"))
				.count();
		}
		catch (IOException ex) {
			throw new IllegalStateException("cannot list the temp dir", ex);
		}
	}

	/**
	 * A skill with its drafted suite and a 0.75 baseline, for the git cases. The baseline
	 * is in the commit message, so the value is asserted rather than incidental.
	 */
	private static SkillPublishable skillPublishable(String description, String workflowStep) {
		Skill skill = new Skill(SKILL_NAME, description, "## Workflow\n1. " + workflowStep + "\n");
		EvalSuite evals = new EvalSuite(SKILL_NAME, List.of(new EvalSuite.Eval(1, "receive a chilled pallet",
				"accepted after a check", List.of(), List.of("must apply FEFO"))));
		return new SkillPublishable(skill, evals,
				new LifecycleStamper().stamp("cafebabe000000000000000000000000000000000000000000000000000000", 0.75));
	}

	private static String runGit(String... args) {
		List<String> command = new java.util.ArrayList<>(List.of("git", "-c", "core.askpass=false"));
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
