/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.poc.alignment;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.stream.Stream;

import com.embabel.agent.skills.Skills;
import com.embabel.agent.skills.support.LoadedSkill;
import org.iromu.embabel.smith.specsource.PackContentHasher;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P1: where the runtime-wired alignment checker resolves the prescribed skill text from,
 * and how that text is pinned against post-run edits. Three findings settle design D4:
 * the pack {@code contentHash} covers the YAML surface only, the platform offers the
 * skill text at load time, and an ingest-time registry keyed by the pack hash is the one
 * mechanism that pins the documents without a format change.
 *
 * @author Ivan Rodriguez
 */
class PrescriptionSourceProbeTest {

	/**
	 * A phrase from the shipped SKILL.md body, quoted as the prescription the run
	 * follows.
	 */
	private static final String PRESCRIPTION_PHRASE = "Quote the figures the script printed";

	@TempDir
	Path tmp;

	@Test
	void thePackHashPinsTheYamlSurfaceButNotTheSkillDocuments() throws IOException {
		Path source = shippedPackInto(this.tmp.resolve("hash"));
		ResolvedSpec select = packOf(SpecSource.parse("folder:" + source).resolve(), "skill-first-select");

		assertThat(source.resolve("skills/workspace-inventory/SKILL.md"))
			.as("the skill documents live at the source root, above every pack root the hash covers")
			.exists();

		String atIngest = select.contentHash();
		append(source.resolve("skills/workspace-inventory/SKILL.md"), "\nA post-run edit to the skill.\n");
		assertThat(PackContentHasher.hash(select.root()))
			.as("editing the skill document leaves the pack hash untouched: the allowlist never saw it")
			.isEqualTo(atIngest);

		append(select.root().resolve("steps/select.yml"), "\n# a post-run edit to a hashed file\n");
		assertThat(PackContentHasher.hash(select.root()))
			.as("the control: an edit inside the hashed surface moves the hash")
			.isNotEqualTo(atIngest);
	}

	@Test
	void thePlatformOffersTheSkillTextTheRegistrySnapshots() throws IOException {
		Path source = shippedPackInto(this.tmp.resolve("platform"));

		Skills skills = new Skills("probe-skills", "the probe's container", List.of())
			.withLocalSkills(source.resolve("skills").toString());
		LoadedSkill workspace = skills.getSkills()
			.stream()
			.filter((skill) -> skill.getName().equals("workspace-inventory"))
			.findFirst()
			.orElseThrow(() -> new IllegalStateException("the platform did not load the shipped skill"));

		assertThat(workspace.getInstructions())
			.as("the platform carries the SKILL.md body on the loaded skill, at load time")
			.contains(PRESCRIPTION_PHRASE);
		assertThat(workspace.getBasePath()).isEqualTo(source.resolve("skills/workspace-inventory"));
	}

	@Test
	void theRegistrySnapshotSurvivesPostRunEditsAndDegradesOnHashDrift() throws IOException {
		Path source = shippedPackInto(this.tmp.resolve("registry"));
		ResolvedSpecSource resolved = SpecSource.parse("folder:" + source).resolve();
		SkillPrescriptionRegistry registry = SkillPrescriptionRegistry.snapshot(resolved.packs());

		ResolvedSpec select = packOf(resolved, "skill-first-select");
		String pinned = registry.prescription("skill-first-select", select.contentHash(), "workspace-inventory")
			.orElseThrow();
		assertThat(pinned)
			.as("the chain the checker walks: pack name to resolved root to the shared skills folder to the text")
			.contains(PRESCRIPTION_PHRASE);
		ResolvedSpec script = packOf(resolved, "skill-first-script");
		assertThat(registry.prescription("skill-first-script", script.contentHash(), "workspace-inventory"))
			.as("a sibling definition reaches the same shared skill, under its own pack hash")
			.isPresent();

		append(source.resolve("skills/workspace-inventory/SKILL.md"), "\nA post-run edit to the skill.\n");
		String afterEdit = registry.prescription("skill-first-select", select.contentHash(), "workspace-inventory")
			.orElseThrow();
		assertThat(afterEdit).as("the snapshot is immune to an edit made after the run")
			.contains(PRESCRIPTION_PHRASE)
			.doesNotContain("A post-run edit");

		append(select.root().resolve("steps/select.yml"), "\n# a post-run edit to a hashed file\n");
		String drifted = PackContentHasher.hash(select.root());
		assertThat(drifted).isNotEqualTo(select.contentHash());
		assertThat(registry.prescription("skill-first-select", drifted, "workspace-inventory"))
			.as("a version the snapshot never saw misses: the checker degrades to no verdict, not a wrong one")
			.isEmpty();
	}

	@Test
	void theActivationServesTheLoadedTextNotTheLiveDisk() throws IOException {
		Path source = shippedPackInto(this.tmp.resolve("activation"));
		Skills skills = new Skills("probe-skills", "the probe's container", List.of())
			.withLocalSkills(source.resolve("skills").toString());

		String before = skills.activate("workspace-inventory");
		append(source.resolve("skills/workspace-inventory/SKILL.md"), "\nA post-load edit.\n");
		String after = skills.activate("workspace-inventory");

		assertThat(after)
			.as("the activation text is served from the loaded metadata, so the ingest-time snapshot is what a run sees")
			.isEqualTo(before);
	}

	private Path shippedPackInto(Path into) throws IOException {
		Path shipped = agentSpecs().resolve("skill-first-agent");
		try (Stream<Path> walk = Files.walk(shipped)) {
			for (Path path : walk.toList()) {
				Path destination = into.resolve(shipped.relativize(path).toString());
				if (Files.isDirectory(path)) {
					Files.createDirectories(destination);
				}
				else {
					Files.createDirectories(destination.getParent());
					Files.copy(path, destination, StandardCopyOption.REPLACE_EXISTING);
				}
			}
		}
		return into;
	}

	private static ResolvedSpec packOf(ResolvedSpecSource resolved, String name) {
		return resolved.packs()
			.stream()
			.filter((pack) -> pack.name().equals(name))
			.findFirst()
			.orElseThrow(() -> new IllegalStateException("the source resolved no pack named " + name));
	}

	private static void append(Path file, String text) throws IOException {
		Files.writeString(file, text, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
	}

	private static Path agentSpecs() {
		Path dir = Path.of("").toAbsolutePath();
		while (dir != null) {
			Path candidate = dir.resolve("agent-specs");
			if (Files.isDirectory(candidate)) {
				return candidate;
			}
			dir = dir.getParent();
		}
		throw new IllegalStateException("Could not locate the repository's agent-specs directory");
	}

}
