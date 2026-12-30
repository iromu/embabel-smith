/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.guardrails;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies the prescription registry's pinning: the snapshot answers with the text the
 * ingest saw, a disk edit after the snapshot cannot move it, and a lookup under a hash
 * the snapshot does not hold misses rather than guessing.
 */
class SkillPrescriptionsTest {

	private static final String SNAPSHOTTED = "the snapshotted text";

	@TempDir
	Path tempDir;

	@Test
	void theSnapshotIsPinnedAgainstADiskEdit() throws IOException {
		Path skillMd = writeSkill("spec/skills/test-skill", SNAPSHOTTED);
		SkillPrescriptions registry = registryOf("spec", "hash-at-ingest");
		Files.writeString(skillMd, "the edited text");
		assertThat(registry.prescription("test-spec", "test-skill")).contains(SNAPSHOTTED);
		assertThat(registry.prescription("test-spec", "hash-at-ingest", "test-skill")).contains(SNAPSHOTTED);
	}

	@Test
	void aLookupUnderADriftedHashMisses() throws IOException {
		writeSkill("spec/skills/test-skill", SNAPSHOTTED);
		SkillPrescriptions registry = registryOf("spec", "hash-at-ingest");
		assertThat(registry.prescription("test-spec", "drifted-hash", "test-skill")).isEmpty();
	}

	@Test
	void anUnknownSpecOrSkillMisses() throws IOException {
		writeSkill("spec/skills/test-skill", SNAPSHOTTED);
		SkillPrescriptions registry = registryOf("spec", "hash-at-ingest");
		assertThat(registry.prescription("other-spec", "test-skill")).isEmpty();
		assertThat(registry.prescription("other-spec", "hash-at-ingest", "test-skill")).isEmpty();
		assertThat(registry.prescription("test-spec", "no-such-skill")).isEmpty();
	}

	@Test
	void theSharedFolderIsScanned() throws IOException {
		writeSkill("skills/shared-skill", "the shared text");
		SkillPrescriptions registry = registryOf("spec", "hash-at-ingest");
		assertThat(registry.prescription("test-spec", "shared-skill")).contains("the shared text");
	}

	@Test
	void aSpecWithoutSkillsSnapshotsToNothing() {
		SkillPrescriptions registry = registryOf("spec", "hash-at-ingest");
		assertThat(registry.prescription("test-spec", "test-skill")).isEmpty();
	}

	@Test
	void theEmptyRegistryAnswersNothing() {
		assertThat(SkillPrescriptions.empty().prescription("test-spec", "test-skill")).isEmpty();
		assertThat(SkillPrescriptions.empty().prescription("test-spec", "hash", "test-skill")).isEmpty();
	}

	@Test
	void anOwnSkillShadowsASharedOneOfTheSameName() throws IOException {
		writeSkill("spec/skills/collide", "the own text");
		writeSkill("skills/collide", "the shared text");
		SkillPrescriptions registry = registryOf("spec", "hash-at-ingest");
		assertThat(registry.prescription("test-spec", "collide")).contains("the own text");
	}

	@Test
	void theDeclaredNameHitsAndTheFolderNameStillAnswers() throws IOException {
		writeSkill("spec/skills/folder-name", """
				---
				name: the-declared-name
				description: a skill that names itself otherwise
				---
				the prescribed text
				""");
		SkillPrescriptions registry = registryOf("spec", "hash-at-ingest");
		assertThat(registry.prescription("test-spec", "the-declared-name").orElse("")).contains("the prescribed text");
		assertThat(registry.prescription("test-spec", "folder-name").orElse("")).contains("the prescribed text");
	}

	@Test
	void aDuplicateSpecNameKeepsTheFirstSnapshot() throws IOException {
		writeSkill("spec/skills/test-skill", SNAPSHOTTED);
		SkillPrescriptions registry = SkillPrescriptions
			.snapshot(List.of(new ResolvedSpec(this.tempDir.resolve("spec"), "test-spec", "first-hash", true),
					new ResolvedSpec(this.tempDir.resolve("other"), "test-spec", "second-hash", true)));
		assertThat(registry.prescription("test-spec", "first-hash", "test-skill")).contains(SNAPSHOTTED);
		assertThat(registry.prescription("test-spec", "second-hash", "test-skill")).isEmpty();
	}

	@Test
	void aRuntimeFolderSkillIsFoundThroughTheRegistryFallback() throws IOException {
		writeSkill("runtime-skills/global-skill", "the runtime text");
		SkillPrescriptions registry = SkillPrescriptions.snapshot(
				List.of(new ResolvedSpec(this.tempDir.resolve("spec"), "test-spec", "hash-at-ingest", true)),
				this.tempDir.resolve("runtime-skills"));
		assertThat(registry.prescription("test-spec", "global-skill")).contains("the runtime text");
		assertThat(registry.prescription("test-spec", "hash-at-ingest", "global-skill")).isEmpty();
	}

	private SkillPrescriptions registryOf(String specDir, String contentHash) {
		return SkillPrescriptions
			.snapshot(List.of(new ResolvedSpec(this.tempDir.resolve(specDir), "test-spec", contentHash, true)));
	}

	private Path writeSkill(String under, String text) throws IOException {
		Path folder = this.tempDir.resolve(under);
		Files.createDirectories(folder);
		Path skillMd = folder.resolve("SKILL.md");
		Files.writeString(skillMd, text);
		return skillMd;
	}

}
