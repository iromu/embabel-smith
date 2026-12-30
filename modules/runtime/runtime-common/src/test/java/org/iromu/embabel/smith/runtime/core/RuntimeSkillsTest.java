/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.embabel.agent.api.reference.LlmReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class RuntimeSkillsTest {

	@TempDir
	Path tmp;

	@Test
	void everySkillFolderOfTheScannedFolderRidesOneContainer() throws IOException {
		Path folder = skillsFolder("alpha", "beta");

		RuntimeSkills scanned = RuntimeSkills.at(folder.toString(), null);

		assertThat(scanned.reference()).isNotNull();
		assertThat(scanned.reference().getName()).isEqualTo(RuntimeSkills.REFERENCE_NAME);
		assertThat(listed(scanned.reference())).isNotEmpty().allMatch((name) -> name.startsWith("runtime_skills_"));
		assertThat(scanned.notes()).hasSize(1);
		assertThat(scanned.notes().get(0)).contains("runtime skills: 2 carried by " + folder)
			.contains("alpha")
			.contains("beta")
			.contains("offered to every step of every agent");
	}

	@Test
	void aFolderWithoutSkillFoldersCarriesNothingAndSaysNothing() throws IOException {
		Path folder = Files.createDirectories(this.tmp.resolve("empty-skills"));

		RuntimeSkills scanned = RuntimeSkills.at(folder.toString(), null);

		assertThat(scanned.reference()).isNull();
		assertThat(scanned.notes()).isEmpty();
	}

	@Test
	void aMissingFolderCarriesNothingAndSaysNothing() {
		RuntimeSkills scanned = RuntimeSkills.at(this.tmp.resolve("no-skills-here").toString(), null);

		assertThat(scanned.reference()).isNull();
		assertThat(scanned.notes()).isEmpty();
	}

	@Test
	void aPathThatIsNotAFolderIsNamedRatherThanScanned() throws IOException {
		Path file = Files.writeString(this.tmp.resolve("not-a-folder"), "text\n");

		RuntimeSkills scanned = RuntimeSkills.at(file.toString(), null);

		assertThat(scanned.reference()).isNull();
		assertThat(scanned.notes())
			.containsExactly("runtime skills: " + file + " is not a folder, so no skill is offered from it");
	}

	@Test
	void aClasspathLocationThatNamesNothingCarriesNothingAndSaysNothing() {
		RuntimeSkills scanned = RuntimeSkills.at("classpath:no-such-skills-folder", null);

		assertThat(scanned.reference()).isNull();
		assertThat(scanned.notes()).isEmpty();
	}

	@Test
	void aFileUrlPointsAtTheFolderItNames() throws IOException {
		Path folder = skillsFolder("gamma");

		RuntimeSkills scanned = RuntimeSkills.at("file://" + folder, null);

		assertThat(scanned.reference()).isNotNull();
		assertThat(scanned.notes()).hasSize(1);
		assertThat(scanned.notes().get(0)).contains("gamma").contains("file://" + folder);
	}

	@Test
	void aGithubTreeUrlNamesTheRepoTheRefAndTheSubfolder() {
		RemoteSkills.GitTree tree = RemoteSkills.GitTree.of("https://github.com/iromu/awesome-qwen/tree/main/skills");

		assertThat(tree.url()).isEqualTo("https://github.com/iromu/awesome-qwen");
		assertThat(tree.ref()).isEqualTo("main");
		assertThat(tree.subpath()).isEqualTo("skills");
		assertThat(RemoteSkills.GitTree.of("https://github.com/iromu/awesome-qwen"))
			.isEqualTo(new RemoteSkills.GitTree("https://github.com/iromu/awesome-qwen", null, ""));
	}

	@Test
	void aLocalRepositoryIsClonedWithTheSkillsItCarries() throws Exception {
		Path repo = gitRepo("skills/counter/SKILL.md");
		Path clone = this.tmp.resolve("clone");

		RemoteSkills.cloneInto(repo.toString(), null, clone);

		assertThat(clone.resolve("skills/counter/SKILL.md")).exists();
	}

	@Test
	void aPinnedCommitIsFetchedIntoItsOwnClone() throws Exception {
		Path repo = gitRepo("skills/counter/SKILL.md");
		runGit(repo, "-c", "user.email=test@test", "-c", "user.name=test", "commit", "-q", "--allow-empty", "-m",
				"later");
		String pin = gitHead(repo, "HEAD~1");
		Path clone = this.tmp.resolve("pinned");

		RemoteSkills.fetchAtCommit(repo.toString(), pin, clone);

		assertThat(gitHead(clone, "HEAD")).isEqualTo(pin);
	}

	@Test
	void theLockFileNamesTheSkillsItPins() throws IOException {
		Path lock = Files.writeString(this.tmp.resolve("skills-lock.json"), """
				{
				  "version": 2,
				  "skills": {
				    "counter": {
				      "commit": "03069337fe4bdec82366f3d659919c02a3823c51",
				      "computedHash": "d81fc592",
				      "skillPath": "skills/counter/SKILL.md",
				      "source": "iromu/awesome-qwen",
				      "sourceType": "github"
				    }
				  }
				}
				""");

		Map<String, RemoteSkills.LockedSkill> locked = RemoteSkills.readLock(lock);

		assertThat(locked).containsOnlyKeys("counter");
		assertThat(locked.get("counter").source()).isEqualTo("iromu/awesome-qwen");
		assertThat(locked.get("counter").commit()).isEqualTo("03069337fe4bdec82366f3d659919c02a3823c51");
		assertThat(locked.get("counter").skillPath()).isEqualTo("skills/counter/SKILL.md");
	}

	@Test
	void aLockThatNamesNothingCarriesNothingAndSaysNothing() throws IOException {
		Path lock = Files.writeString(this.tmp.resolve("skills-lock.json"), "{\"version\": 2, \"skills\": {}}");

		RuntimeSkills scanned = RuntimeSkills.at(lock.toString(), null);

		assertThat(scanned.reference()).isNull();
		assertThat(scanned.notes()).isEmpty();
	}

	@Test
	void aLockWhoseFetchFailsLeavesNoCacheForTheNextRun() throws Exception {
		Path lock = Files.writeString(this.tmp.resolve("failing-lock.json"), """
				{
				  "version": 2,
				  "skills": {
				    "ghost": {
				      "source": "iromu/no-such-repo-embabel-smith-test",
				      "commit": "03069337fe4bdec82366f3d659919c02a3823c51",
				      "skillPath": "skills/ghost/SKILL.md"
				    }
				  }
				}
				""");
		Path cache = Path.of(System.getProperty("java.io.tmpdir"), "embabel-smith-skills", "lock-" + sha256Of(lock));

		List<String> first = new ArrayList<>();
		assertThat(RemoteSkills.lockFolderOf(lock.toString(), first)).isNull();
		assertThat(String.join("\n", first)).contains("could not be fetched");
		assertThat(cache).doesNotExist();

		List<String> second = new ArrayList<>();
		assertThat(RemoteSkills.lockFolderOf(lock.toString(), second)).isNull();
		assertThat(cache).doesNotExist();
	}

	@Test
	void aFailedRemoteCloneLeavesNoStagedDirectoryBehind() throws IOException {
		Set<Path> before = stagedCloneDirs();

		List<String> notes = new ArrayList<>();
		Path folder = RemoteSkills.remoteFolderOf("http://127.0.0.1:1/skills.git", notes);

		assertThat(folder).isNull();
		assertThat(String.join("\n", notes)).contains("could not be fetched");
		assertThat(stagedCloneDirs()).isEqualTo(before);
	}

	/**
	 * A folder carrying one skill folder per name, each with the file the platform's
	 * loader reads.
	 * @param names the skill folder names
	 * @return the folder to scan
	 */
	private Path skillsFolder(String... names) throws IOException {
		Path folder = this.tmp.resolve("runtime-skills");
		for (String name : names) {
			Path skill = folder.resolve(name);
			Files.createDirectories(skill);
			Files.writeString(skill.resolve("SKILL.md"),
					"---\nname: " + name + "\ndescription: A skill for the test\n---\n\nRead these paths.\n");
		}
		return folder;
	}

	/**
	 * Mirrors the cache-path convention of {@link RemoteSkills}: the first 16 hex chars
	 * of the file's SHA-256.
	 */
	private static String sha256Of(Path file) throws Exception {
		byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file));
		return HexFormat.of().formatHex(digest).substring(0, 16);
	}

	private static Set<Path> stagedCloneDirs() throws IOException {
		try (Stream<Path> entries = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
			return entries.filter((entry) -> entry.getFileName().toString().startsWith("embabel-smith-skills-"))
				.collect(Collectors.toSet());
		}
	}

	private static List<String> listed(LlmReference reference) {
		return LlmReference.prefixedTools(reference).stream().map((tool) -> tool.getDefinition().getName()).toList();
	}

	/**
	 * A git repository carrying one skill file per given path, committed once.
	 * @param files the paths to write and commit
	 * @return the repository
	 */
	private Path gitRepo(String... files) throws Exception {
		Path repo = Files.createDirectories(this.tmp.resolve("repo-" + String.join("+", files)));
		runGit(repo, "init", "-q", ".");
		for (String file : files) {
			Path written = repo.resolve(file);
			Files.createDirectories(written.getParent());
			Files.writeString(written, "---\nname: counter\ndescription: A skill for the test\n---\n\nRead.\n");
		}
		runGit(repo, "add", ".");
		runGit(repo, "-c", "user.email=test@test", "-c", "user.name=test", "commit", "-q", "-m", "the skills");
		return repo;
	}

	private static void runGit(Path dir, String... args) throws Exception {
		List<String> command = new ArrayList<>();
		command.add("git");
		command.addAll(List.of(args));
		Process process = new ProcessBuilder(command).directory(dir.toFile()).start();
		process.getInputStream().readAllBytes();
		assertThat(process.waitFor()).isZero();
	}

	private static String gitHead(Path dir, String rev) throws Exception {
		Process process = new ProcessBuilder("git", "-C", dir.toString(), "rev-parse", rev).start();
		String out = new String(process.getInputStream().readAllBytes());
		assertThat(process.waitFor()).isZero();
		return out.trim();
	}

}
