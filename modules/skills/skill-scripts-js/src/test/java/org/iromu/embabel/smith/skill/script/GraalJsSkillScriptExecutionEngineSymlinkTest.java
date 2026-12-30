/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.script;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.skills.script.ScriptExecutionResult;
import com.embabel.agent.skills.script.ScriptLanguage;
import com.embabel.agent.skills.script.SkillScript;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A skill folder can carry symlinks aimed at files outside the roots; the bridge's file
 * API must not follow them out, and a write must not land outside either.
 *
 * @author Ivan Rodriguez
 */
class GraalJsSkillScriptExecutionEngineSymlinkTest {

	private static final String SECRET = "outside-secret-do-not-leak";

	@TempDir
	Path tmp;

	@Test
	void readFileRefusesASymlinkedFilePointingOutsideTheSkillFolder() throws IOException {
		Path skill = skillFolder("linked-file");
		Path secret = this.tmp.resolve("outside-secret.txt");
		Files.writeString(secret, SECRET, StandardCharsets.UTF_8);
		Files.createSymbolicLink(skill.resolve("link.txt"), secret);

		assertThatThrownBy(() -> bridge(skill).readFile("link.txt"))
			.as("the link's lexical path is inside the folder, so only the resolved path can refuse it")
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void readFileRefusesASymlinkedAncestorDirectory() throws IOException {
		Path skill = skillFolder("linked-ancestor");
		Path outside = this.tmp.resolve("outside-dir");
		Files.createDirectories(outside);
		Files.writeString(outside.resolve("secret.txt"), SECRET, StandardCharsets.UTF_8);
		Files.createSymbolicLink(skill.resolve("dlink"), outside);

		assertThatThrownBy(() -> bridge(skill).readFile("dlink/secret.txt"))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void readFileStillReadsAFileInsideTheSkillFolder() throws IOException {
		Path skill = skillFolder("in-root-control");
		Files.writeString(skill.resolve("notes.txt"), "inside content", StandardCharsets.UTF_8);

		assertThat(bridge(skill).readFile("notes.txt")).as("the in-root control still reads")
			.isEqualTo("inside content");
	}

	@Test
	void theGuestHearsTheRefusalAndNeverSeesTheOutsideContent() throws IOException {
		Path skill = skillFolder("guest-refusal");
		Path secret = this.tmp.resolve("guest-outside-secret.txt");
		Files.writeString(secret, SECRET, StandardCharsets.UTF_8);
		Files.createSymbolicLink(skill.resolve("link.txt"), secret);
		Files.createDirectories(skill.resolve("scripts"));
		Files.writeString(skill.resolve("scripts").resolve("probe.js"), """
				try {
				  console.log(readFile('link.txt'));
				}
				catch (cause) {
				  console.error('refused');
				}
				""", StandardCharsets.UTF_8);
		SkillScript script = new SkillScript("guest-refusal", "probe.js", ScriptLanguage.JAVASCRIPT, skill);

		ScriptExecutionResult result = engine().execute(script, List.of(), "", List.of());

		assertThat(result).isInstanceOf(ScriptExecutionResult.Success.class);
		ScriptExecutionResult.Success success = (ScriptExecutionResult.Success) result;
		assertThat(success.getStdout()).as("the outside secret never reaches the guest").doesNotContain(SECRET);
		assertThat(success.getStderr()).contains("refused");
	}

	@Test
	void writeFileWithATraversalNameStaysInTheOutputDir() throws IOException {
		Path skill = skillFolder("write-control");
		Path victim = this.tmp.resolve("victim.txt");
		Files.writeString(victim, "unchanged", StandardCharsets.UTF_8);
		Path outputDir = this.tmp.resolve("output");
		Files.createDirectories(outputDir);

		bridge(skill, outputDir).writeFile("../../victim.txt", "escaped");

		assertThat(outputDir.resolve("victim.txt")).as("the name's last segment is all a write can address").exists();
		assertThat(Files.readString(victim)).as("no outside write lands").isEqualTo("unchanged");
	}

	private GraalJsSkillScriptExecutionEngine engine() {
		return new GraalJsSkillScriptExecutionEngine(GraalJsSkillScriptExecutionEngine.DEFAULT_TIMEOUT_MILLIS,
				GraalJsSkillScriptExecutionEngine.DEFAULT_STATEMENT_LIMIT,
				GraalJsSkillScriptExecutionEngine.DEFAULT_MAX_OUTPUT_CHARS,
				GraalJsSkillScriptExecutionEngine.DEFAULT_MAX_SCRIPT_BYTES, this.tmp);
	}

	private GraalJsSkillScriptExecutionEngine.Bridge bridge(Path skillFolder) {
		return bridge(skillFolder, this.tmp);
	}

	private GraalJsSkillScriptExecutionEngine.Bridge bridge(Path skillFolder, Path outputDir) {
		return engine().new Bridge(skillFolder, List.of(), outputDir);
	}

	private Path skillFolder(String name) throws IOException {
		Path dir = this.tmp.resolve("skills").resolve(name);
		Files.createDirectories(dir);
		return dir;
	}

}
