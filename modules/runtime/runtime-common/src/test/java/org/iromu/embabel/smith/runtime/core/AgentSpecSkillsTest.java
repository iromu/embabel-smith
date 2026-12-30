/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSpecSkillsTest {

	@TempDir
	Path tmp;

	@Test
	void anAgentsOwnSkillsAreOfferedUnderItsOwnName() throws IOException {
		Path spec = specWith("solo", "own", "notes", "Where things live.");

		AgentSpecSkills skills = AgentSpecSkills.at(spec, "solo");

		assertThat(skills.carried().get("notes")).isNotNull();
		assertThat(skills.carried().get("notes").getName()).isEqualTo("solo-skills");
		assertThat(skills.references()).extracting((reference) -> reference.getName()).containsExactly("solo-skills");
	}

	@Test
	void aFoldersSharedSkillsAreOfferedUnderSharedSkills() throws IOException {
		sharedSkill("shared-notes", "Where things live, for everyone in this folder.");
		Path spec = specWith("solo", null, null, null);

		AgentSpecSkills skills = AgentSpecSkills.at(spec, "solo");

		assertThat(skills.carried().get("shared-notes").getName()).isEqualTo(AgentSpecSkills.SHARED_REFERENCE_NAME);
	}

	@Test
	void aShadowedNameIsServedByTheAgentsOwnCopyAndSaysWhichFolderAnswered() throws IOException {
		sharedSkill("notes", "The shared copy.");
		Path spec = specWith("solo", "own", "notes", "The agent's own copy.");

		AgentSpecSkills skills = AgentSpecSkills.at(spec, "solo");

		assertThat(skills.carried().get("notes").getName()).isEqualTo("solo-skills");
		// Both folders are named by Path, which is the ruling this case exists for: the
		// answer to "which copy ran" is read from where the loader says it loaded from,
		// not from the skill's own text.
		assertThat(skills.notes())
			.anyMatch((line) -> line.contains("shadowed") && line.contains(spec.resolve("skills/own").toString())
					&& line.contains(this.tmp.resolve("skills/notes").toString()));
	}

	@Test
	void aFolderTheLoaderRefusesIsNamedAndTheRestCarryOn() throws IOException {
		Path spec = specWith("solo", "own", "good", "Readable.");
		// A metadata value that is a list rather than a string drops the whole skill from
		// the loader, which is the refusal this asserts rather than a refusal invented to
		// suit the test.
		Path broken = Files.createDirectories(spec.resolve("skills/broken"));
		Files.writeString(broken.resolve("SKILL.md"),
				"---\nname: broken\ndescription: Refused\nmetadata:\n  tag:\n    - one\n---\n\nBody.\n");

		AgentSpecSkills skills = AgentSpecSkills.at(spec, "solo");

		assertThat(skills.carried()).containsKey("good");
		assertThat(skills.carried()).doesNotContainKey("broken");
		assertThat(skills.notes()).anyMatch((line) -> line.contains("refused") && line.contains("broken"));
	}

	@Test
	void theScriptStateIsStatedWithTheSwitchThatChangesIt() throws IOException {
		Path spec = specWith("solo", "own", "notes", "Notes with scripts.");
		Files.createDirectories(spec.resolve("skills/own/scripts"));
		Files.writeString(spec.resolve("skills/own/scripts/count.sh"), "echo 1\n");

		AgentSpecSkills skills = AgentSpecSkills.at(spec, "solo");

		assertThat(skills.notes()).anyMatch((line) -> line.contains("skill scripts")
				&& line.contains(AgentSpecSkills.SCRIPT_ENGINE_PROPERTY) && line.contains("not executed"));
	}

	@Test
	void aSpecWithNoSkillsAnywhereReportsNothing() throws IOException {
		Path spec = specWith("solo", null, null, null);

		assertThat(AgentSpecSkills.at(spec, "solo").notes()).isEmpty();
	}

	private Path specWith(String agentName, String ownFolder, String skillName, String description) throws IOException {
		Path spec = Files.createDirectories(this.tmp.resolve(agentName));
		Files.writeString(spec.resolve("manifest.yml"), "name: " + agentName + "\nversion: 0.1.0\n");
		if (skillName != null) {
			Path skill = Files.createDirectories(spec.resolve("skills/" + (ownFolder != null ? ownFolder : skillName)));
			Files.writeString(skill.resolve("SKILL.md"),
					"---\nname: " + skillName + "\ndescription: " + description + "\n---\n\nRead the paths.\n");
		}
		return spec;
	}

	private void sharedSkill(String skillName, String description) throws IOException {
		Path skill = Files.createDirectories(this.tmp.resolve("skills/" + skillName));
		Files.writeString(skill.resolve("SKILL.md"),
				"---\nname: " + skillName + "\ndescription: " + description + "\n---\n\nRead the paths.\n");
	}

}
