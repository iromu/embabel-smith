/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.skill;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Guards what {@code GET /api/skills} reports about a directory of published skills — in
 * particular that a folder the framework's loader refuses is absent rather than
 * half-listed, which is the failure shape that would otherwise put a phantom skill on the
 * canvas.
 *
 * @author Ivan Rodriguez
 */
class SkillControllerTest {

	@TempDir
	Path library;

	@Nested
	class WithPublishedSkills {

		@Test
		void listsEachSkillWithItsDescriptionAndScriptCount() throws Exception {
			writeSkill("notes-helper", "Use when summarising notes.", List.of("scripts/summarise.js"));
			mvc().perform(get("/api/skills"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].name").value("notes-helper"))
				.andExpect(jsonPath("$[0].description").value("Use when summarising notes."))
				.andExpect(jsonPath("$[0].scripts").value(1));
		}

		@Test
		void reportsNoScriptsForAnInstructionsOnlySkill() throws Exception {
			writeSkill("quiet-skill", "Use when nothing else applies.", List.of());
			mvc().perform(get("/api/skills")).andExpect(status().isOk()).andExpect(jsonPath("$[0].scripts").value(0));
		}

		@Test
		void omitsAFolderTheLoaderRefusesInsteadOfListingItPartially() throws Exception {
			writeSkill("good-skill", "Use when reading a good skill.", List.of());
			// Frontmatter with no description is the refusal the directory loader makes.
			var broken = SkillControllerTest.this.library.resolve("broken-skill");
			Files.createDirectories(broken);
			Files.writeString(broken.resolve("SKILL.md"), "---\nname: \"broken-skill\"\n---\n\nBody.\n");
			mvc().perform(get("/api/skills"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].name").value("good-skill"));
		}

	}

	@Nested
	class WithoutAConfiguredLibrary {

		@Test
		void returnsAnEmptyListWhenTheDirectoryDoesNotExist() throws Exception {
			var missing = SkillControllerTest.this.library.resolve("never-written-" + UUID.randomUUID());
			mvc(missing.toString()).perform(get("/api/skills"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$").isEmpty());
		}

		@Test
		void returnsAnEmptyListWhenNoDirectoryIsConfigured() throws Exception {
			mvc("").perform(get("/api/skills")).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
		}

	}

	private MockMvc mvc() {
		return mvc(SkillControllerTest.this.library.toString());
	}

	private static MockMvc mvc(String skillsDir) {
		return MockMvcBuilders.standaloneSetup(new SkillController(skillsDir)).build();
	}

	private void writeSkill(String name, String description, List<String> scripts) throws IOException {
		var folder = Files.createDirectories(this.library.resolve(name));
		var frontMatter = new StringBuilder("---\nname: \"").append(name)
			.append("\"\ndescription: \"")
			.append(description)
			.append("\"\n---\n\n# ")
			.append(name)
			.append("\n\nUse it well.\n");
		Files.writeString(folder.resolve("SKILL.md"), frontMatter.toString());
		for (String script : scripts) {
			var target = folder.resolve(script);
			Files.createDirectories(target.getParent());
			Files.writeString(target, "// no-op\n");
		}
	}

	@Test
	void listsNothingFromAnEmptyDirectory() throws Exception {
		assertThat(Files.isDirectory(this.library)).isTrue();
		mvc().perform(get("/api/skills")).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
	}

}
