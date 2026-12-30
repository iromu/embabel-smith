/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.graalpy;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Set;

import com.embabel.agent.skills.script.ScriptExecutionResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A skill folder can carry symlinks aimed at files outside the roots; the guest's file
 * API must not follow them out, and a write must not land outside either.
 *
 * @author Ivan Rodriguez
 */
class GraalPySkillScriptExecutionEngineSymlinkTest {

	private static final String SECRET = "outside-secret-do-not-leak";

	@TempDir
	Path tmp;

	@Test
	void aReadThroughASymlinkedFileIsRefusedAndTheOutsideSecretNeverComesBack() throws IOException {
		SkillScriptFileSystem fileSystem = fileSystem();
		Path secret = this.tmp.resolve("outside-secret.txt");
		Files.writeString(secret, SECRET, StandardCharsets.UTF_8);
		Files.createSymbolicLink(this.tmp.resolve("skill").resolve("link.txt"), secret);

		assertThatThrownBy(
				() -> fileSystem.newByteChannel(this.tmp.resolve("skill").resolve("link.txt"), readOptions()))
			.as("the link's lexical path is inside the skill folder, so only the resolved path can refuse it")
			.isInstanceOf(AccessDeniedException.class);
	}

	@Test
	void aReadThroughASymlinkedAncestorDirectoryIsRefused() throws IOException {
		SkillScriptFileSystem fileSystem = fileSystem();
		Path outside = this.tmp.resolve("outside-dir");
		Files.createDirectories(outside);
		Files.writeString(outside.resolve("secret.txt"), SECRET, StandardCharsets.UTF_8);
		Files.createSymbolicLink(this.tmp.resolve("skill").resolve("dlink"), outside);

		assertThatThrownBy(
				() -> fileSystem.newByteChannel(this.tmp.resolve("skill").resolve("dlink/secret.txt"), readOptions()))
			.isInstanceOf(AccessDeniedException.class);
	}

	@Test
	void aWriteThroughASymlinkedAncestorDirectoryCreatesNothingOutside() throws IOException {
		SkillScriptFileSystem fileSystem = fileSystem();
		Path output = this.tmp.resolve("output");
		Path outside = this.tmp.resolve("outside-dir");
		Files.createDirectories(outside);
		Files.createSymbolicLink(output.resolve("sub"), outside);

		assertThatThrownBy(() -> fileSystem.newByteChannel(output.resolve("sub/escape.txt"), writeOptions()))
			.isInstanceOf(AccessDeniedException.class);
		assertThat(outside.resolve("escape.txt")).as("no outside write lands").doesNotExist();
	}

	@Test
	void aPlainFileInsideTheSkillFolderStillReads() throws IOException {
		SkillScriptFileSystem fileSystem = fileSystem();
		Files.writeString(this.tmp.resolve("skill").resolve("notes.txt"), "inside content", StandardCharsets.UTF_8);

		try (SeekableByteChannel channel = fileSystem.newByteChannel(this.tmp.resolve("skill").resolve("notes.txt"),
				readOptions())) {
			assertThat(channel.size()).as("the in-root control reads through the same gate").isPositive();
		}
	}

	@Test
	void aNewFileInsideTheOutputDirStillWrites() throws IOException {
		SkillScriptFileSystem fileSystem = fileSystem();
		Path target = this.tmp.resolve("output").resolve("summary.csv");

		try (SeekableByteChannel channel = fileSystem.newByteChannel(target, writeOptions())) {
			channel.write(ByteBuffer.wrap("a,b\n".getBytes(StandardCharsets.UTF_8)));
		}
		assertThat(target).as("the in-root control writes through the same gate").exists();
	}

	@Test
	void theGuestReadingThroughASkillFolderSymlinkNeverSeesTheOutsideSecret() throws IOException {
		Path skillRoot = PySkillScriptFixtures.skillDir("symlink-read", "run.py", "print(open('link.txt').read())");
		Path secret = this.tmp.resolve("outside-secret.txt");
		Files.writeString(secret, SECRET, StandardCharsets.UTF_8);
		Files.createSymbolicLink(skillRoot.resolve("symlink-read").resolve("link.txt"), secret);
		// Patient timeout: the first GraalPy context in a JVM pays interpreter startup,
		// which must not be mistaken for the script's own runtime.
		GraalPySkillScriptExecutionEngine patient = new GraalPySkillScriptExecutionEngine(120_000L,
				GraalPySkillScriptExecutionEngine.DEFAULT_STATEMENT_LIMIT,
				GraalPySkillScriptExecutionEngine.DEFAULT_MAX_OUTPUT_CHARS,
				GraalPySkillScriptExecutionEngine.DEFAULT_MAX_SCRIPT_BYTES, this.tmp);

		ScriptExecutionResult result = patient
			.execute(PySkillScriptFixtures.script(skillRoot, "symlink-read", "run.py"), List.of(), "", List.of());

		assertThat(result).isInstanceOf(ScriptExecutionResult.Failure.class);
		ScriptExecutionResult.Failure failure = (ScriptExecutionResult.Failure) result;
		assertThat(failure.getError()).doesNotContain(SECRET);
	}

	private SkillScriptFileSystem fileSystem() throws IOException {
		Path skill = this.tmp.resolve("skill");
		Path staged = this.tmp.resolve("staged");
		Path output = this.tmp.resolve("output");
		Files.createDirectories(skill);
		Files.createDirectories(staged);
		Files.createDirectories(output);
		return new SkillScriptFileSystem(skill, staged, output);
	}

	private static Set<StandardOpenOption> readOptions() {
		return Set.of(StandardOpenOption.READ);
	}

	private static Set<StandardOpenOption> writeOptions() {
		return Set.of(StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
	}

}
