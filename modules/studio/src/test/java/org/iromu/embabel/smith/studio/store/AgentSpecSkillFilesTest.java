/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests for the skill-file capture: the folders read are the ones the runtime
 * resolves a step's {@code references} against — the spec's own {@code skills/} and the
 * immediate parent's, own shadowing shared — and only text files are read.
 */
class AgentSpecSkillFilesTest {

	@TempDir
	Path root;

	@Test
	void readsTheSpecOwnSkillFolder() throws IOException {
		Path spec = writeSpec("survey");
		writeSkill(spec.resolve("skills/repo-map"), "SKILL.md", "# Repo map\n\nWhere things live.");
		writeSkill(spec.resolve("skills/repo-map/scripts"), "lookup.js", "export default function() {}");

		Map<String, String> files = AgentSpecSkillFiles.capture(spec);

		assertThat(files).containsOnlyKeys("skills/repo-map/SKILL.md", "skills/repo-map/scripts/lookup.js");
		assertThat(files.get("skills/repo-map/SKILL.md")).contains("Where things live.");
	}

	@Test
	void readsTheSharedParentSkillFolder() throws IOException {
		// The spec sits beside a shared skills/ folder — the coding-agent layout, where
		// the
		// survey agent reads a skill the parent folder carries.
		Path shared = root.resolve("coding-agent/skills");
		writeSkill(shared.resolve("repo-map"), "SKILL.md", "# Shared repo map");
		Path spec = writeSpec("coding-agent/survey");

		Map<String, String> files = AgentSpecSkillFiles.capture(spec);

		assertThat(files).containsOnlyKeys("skills/repo-map/SKILL.md");
		assertThat(files.get("skills/repo-map/SKILL.md")).contains("Shared repo map");
	}

	@Test
	void theSpecOwnSkillShadowsTheSharedOne() throws IOException {
		Path parent = root.resolve("agent");
		writeSkill(parent.resolve("skills/repo-map"), "SKILL.md", "# Shared copy");
		Path spec = parent.resolve("survey");
		Files.createDirectories(spec);
		writeSkill(spec.resolve("skills/repo-map"), "SKILL.md", "# Own copy");

		Map<String, String> files = AgentSpecSkillFiles.capture(spec);

		assertThat(files).hasSize(1);
		assertThat(files.get("skills/repo-map/SKILL.md")).isEqualTo("# Own copy");
	}

	@Test
	void skipsBinaryAndNonTextFiles() throws IOException {
		Path spec = writeSpec("survey");
		Path skill = spec.resolve("skills/repo-map");
		writeSkill(skill, "SKILL.md", "# Text");
		Files.write(skill.resolve("diagram.png"), new byte[] { (byte) 0x89, 0x50, 0x4E, 0x47 });
		Files.writeString(skill.resolve("notes.tsv"), "a\tb");

		Map<String, String> files = AgentSpecSkillFiles.capture(spec);

		assertThat(files).containsOnlyKeys("skills/repo-map/SKILL.md");
	}

	@Test
	void aFolderWithoutSkillMdIsNotASkill() throws IOException {
		Path spec = writeSpec("survey");
		Files.createDirectories(spec.resolve("skills/not-a-skill"));
		Files.writeString(spec.resolve("skills/not-a-skill/readme.md"), "# Not a skill");

		Map<String, String> files = AgentSpecSkillFiles.capture(spec);

		assertThat(files).isEmpty();
	}

	@Test
	void aSpecWithNoSkillFolderCapturesNothing() throws IOException {
		Path spec = writeSpec("survey");

		Map<String, String> files = AgentSpecSkillFiles.capture(spec);

		assertThat(files).isEmpty();
	}

	@Test
	void restoreWritesTheCapturedFilesBackUnderASpecDirectory() throws IOException {
		Path spec = writeSpec("survey");
		writeSkill(spec.resolve("skills/repo-map"), "SKILL.md", "# Repo map\n\nWhere things live.");
		writeSkill(spec.resolve("skills/repo-map/scripts"), "lookup.js", "export default function() {}");
		Map<String, String> files = AgentSpecSkillFiles.capture(spec);

		Path restored = root.resolve("restore/survey");
		AgentSpecSkillFiles.restore(files, restored);

		assertThat(restored.resolve("skills/repo-map/SKILL.md")).hasContent("# Repo map\n\nWhere things live.");
		assertThat(restored.resolve("skills/repo-map/scripts/lookup.js")).hasContent("export default function() {}");
	}

	@Test
	void restoreSkipsAnEntryThatClimbsOutOfTheSpecDirectory() throws IOException {
		AgentSpecSkillFiles.restore(Map.of("../escape/SKILL.md", "# Out", "skills/repo-map/SKILL.md", "# In"),
				root.resolve("survey"));

		assertThat(root.resolve("escape/SKILL.md")).doesNotExist();
		assertThat(root.resolve("survey/skills/repo-map/SKILL.md")).hasContent("# In");
	}

	/**
	 * A minimal spec directory: it needs a manifest to be a spec, though capture reads
	 * only skills/.
	 */
	private Path writeSpec(String name) throws IOException {
		Path spec = root.resolve(name);
		Files.createDirectories(spec);
		Files.writeString(spec.resolve("manifest.yml"), "name: " + name + "\n");
		return spec;
	}

	private void writeSkill(Path skillDir, String fileName, String content) throws IOException {
		Files.createDirectories(skillDir);
		Files.writeString(skillDir.resolve(fileName), content);
	}

}
