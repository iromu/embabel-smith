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
 * resolves a step's {@code references} against — the pack's own {@code skills/} and the
 * immediate parent's, own shadowing shared — and only text files are read.
 */
class PackSkillFilesTest {

	@TempDir
	Path root;

	@Test
	void readsThePackOwnSkillFolder() throws IOException {
		Path pack = writePack("survey");
		writeSkill(pack.resolve("skills/repo-map"), "SKILL.md", "# Repo map\n\nWhere things live.");
		writeSkill(pack.resolve("skills/repo-map/scripts"), "lookup.js", "export default function() {}");

		Map<String, String> files = PackSkillFiles.capture(pack);

		assertThat(files).containsOnlyKeys("skills/repo-map/SKILL.md", "skills/repo-map/scripts/lookup.js");
		assertThat(files.get("skills/repo-map/SKILL.md")).contains("Where things live.");
	}

	@Test
	void readsTheSharedParentSkillFolder() throws IOException {
		// The pack sits beside a shared skills/ folder — the coding-agent layout, where
		// the
		// survey agent reads a skill the parent folder carries.
		Path shared = root.resolve("coding-agent/skills");
		writeSkill(shared.resolve("repo-map"), "SKILL.md", "# Shared repo map");
		Path pack = writePack("coding-agent/survey");

		Map<String, String> files = PackSkillFiles.capture(pack);

		assertThat(files).containsOnlyKeys("skills/repo-map/SKILL.md");
		assertThat(files.get("skills/repo-map/SKILL.md")).contains("Shared repo map");
	}

	@Test
	void thePackOwnSkillShadowsTheSharedOne() throws IOException {
		Path parent = root.resolve("agent");
		writeSkill(parent.resolve("skills/repo-map"), "SKILL.md", "# Shared copy");
		Path pack = parent.resolve("survey");
		Files.createDirectories(pack);
		writeSkill(pack.resolve("skills/repo-map"), "SKILL.md", "# Own copy");

		Map<String, String> files = PackSkillFiles.capture(pack);

		assertThat(files).hasSize(1);
		assertThat(files.get("skills/repo-map/SKILL.md")).isEqualTo("# Own copy");
	}

	@Test
	void skipsBinaryAndNonTextFiles() throws IOException {
		Path pack = writePack("survey");
		Path skill = pack.resolve("skills/repo-map");
		writeSkill(skill, "SKILL.md", "# Text");
		Files.write(skill.resolve("diagram.png"), new byte[] { (byte) 0x89, 0x50, 0x4E, 0x47 });
		Files.writeString(skill.resolve("notes.tsv"), "a\tb");

		Map<String, String> files = PackSkillFiles.capture(pack);

		assertThat(files).containsOnlyKeys("skills/repo-map/SKILL.md");
	}

	@Test
	void aFolderWithoutSkillMdIsNotASkill() throws IOException {
		Path pack = writePack("survey");
		Files.createDirectories(pack.resolve("skills/not-a-skill"));
		Files.writeString(pack.resolve("skills/not-a-skill/readme.md"), "# Not a skill");

		Map<String, String> files = PackSkillFiles.capture(pack);

		assertThat(files).isEmpty();
	}

	@Test
	void aPackWithNoSkillFolderCapturesNothing() throws IOException {
		Path pack = writePack("survey");

		Map<String, String> files = PackSkillFiles.capture(pack);

		assertThat(files).isEmpty();
	}

	@Test
	void restoreWritesTheCapturedFilesBackUnderAPackDirectory() throws IOException {
		Path pack = writePack("survey");
		writeSkill(pack.resolve("skills/repo-map"), "SKILL.md", "# Repo map\n\nWhere things live.");
		writeSkill(pack.resolve("skills/repo-map/scripts"), "lookup.js", "export default function() {}");
		Map<String, String> files = PackSkillFiles.capture(pack);

		Path restored = root.resolve("restore/survey");
		PackSkillFiles.restore(files, restored);

		assertThat(restored.resolve("skills/repo-map/SKILL.md")).hasContent("# Repo map\n\nWhere things live.");
		assertThat(restored.resolve("skills/repo-map/scripts/lookup.js")).hasContent("export default function() {}");
	}

	@Test
	void restoreSkipsAnEntryThatClimbsOutOfThePackDirectory() throws IOException {
		PackSkillFiles.restore(Map.of("../escape/SKILL.md", "# Out", "skills/repo-map/SKILL.md", "# In"),
				root.resolve("survey"));

		assertThat(root.resolve("escape/SKILL.md")).doesNotExist();
		assertThat(root.resolve("survey/skills/repo-map/SKILL.md")).hasContent("# In");
	}

	/**
	 * A minimal pack directory: it needs a manifest to be a pack, though capture reads
	 * only skills/.
	 */
	private Path writePack(String name) throws IOException {
		Path pack = root.resolve(name);
		Files.createDirectories(pack);
		Files.writeString(pack.resolve("manifest.yml"), "name: " + name + "\n");
		return pack;
	}

	private void writeSkill(Path skillDir, String fileName, String content) throws IOException {
		Files.createDirectories(skillDir);
		Files.writeString(skillDir.resolve(fileName), content);
	}

}
