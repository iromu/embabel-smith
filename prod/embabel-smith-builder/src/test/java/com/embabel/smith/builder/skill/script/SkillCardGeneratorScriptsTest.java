/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.builder.skill.script;

import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import com.embabel.agent.skills.Skills;
import com.embabel.agent.skills.script.ScriptArtifact;
import com.embabel.agent.skills.script.ScriptExecutionResult;
import com.embabel.smith.skill.script.GraalJsSkillScriptExecutionEngine;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The shipped {@code skill-card-generator} scripts run by this module's own
 * {@link GraalJsSkillScriptExecutionEngine} rather than by Node, against the sandbox's
 * globals — {@code stdin}, {@code console}, {@code process.exit}, {@code readFile},
 * {@code writeFile} — with no {@code require}, no filesystem and no environment. Offline:
 * no model, no endpoint, no network.
 *
 * <p>
 * The skill is copied whole out of the classpath into the pack root, not just its
 * {@code scripts/}: {@code discover_assets.js} appends the style guide and card layout by
 * reading them from its own folder, so a partial copy prints not-found lines and proves
 * something other than what is claimed here.
 *
 * <p>
 * Every expected string was read out of the script it came from. Exit codes are the
 * scripts' documented contract (0, 1, 2, 3) and the artifact asserted is the card the
 * renderer wrote, not what it echoed.
 *
 * @author Ivan Rodriguez
 */
class SkillCardGeneratorScriptsTest {

	private static final String SKILL_NAME = "skill-card-generator";

	private static final String RESOURCE_ROOT = "skills/" + SKILL_NAME;

	// Every marker resolved, which is what the submission gate accepts.
	private static final String CLEAN_CARD = """
			## Description: <br>
			Reads an invoice and reports its line items. <br>

			## Owner
			NVIDIA <br>

			### License/Terms of Use: <br>
			Apache 2.0 <br>

			## Reference(s): <br>
			- [Source](https://github.com/acme/invoices) <br>
			""";

	// Its inferred owner was never confirmed, so it must not be submitted.
	private static final String MARKED_CARD = """
			## Owner
			<span style="color:#d73a49">NVIDIA</span> <!-- VERIFY: inferred --> <br>
			""";

	private final GraalJsSkillScriptExecutionEngine engine = new GraalJsSkillScriptExecutionEngine();

	// The door an agent actually comes through, and a different claim from the runs
	// below: a folder the
	// directory loader refuses still executes its scripts when handed to the engine
	// directly, so the
	// scripts would all be green and offer an agent nothing.
	@Test
	void offersOneToolPerScriptToAnAgent(@TempDir Path packRoot) {
		copySkillFolder(packRoot);

		Skills skills = SkillScriptFixtures.load(packRoot, this.engine);

		assertThat(SkillScriptFixtures.toolNames(skills)).contains(SKILL_NAME + "_discover_assets",
				SKILL_NAME + "_render_card", SKILL_NAME + "_validate_submission");
	}

	@Test
	void rendersTheCardThroughTheSandbox(@TempDir Path packRoot) {
		copySkillFolder(packRoot);

		ScriptExecutionResult.Success run = succeeded(run(packRoot, "render_card.js", contextOf()));

		assertThat(run.getExitCode()).as("a valid context renders").isZero();
		assertThat(run.getStdout()).contains("## Description:").contains("## Skill Version(s):");
		// The card the script wrote with writeFile, read back from the run's artifact
		// directory rather than from what it echoed: the artifact is the deliverable.
		List<ScriptArtifact> artifacts = run.getArtifacts();
		assertThat(artifacts).as("one artifact, the rendered card").hasSize(1);
		assertThat(artifacts.get(0).getName()).isEqualTo("invoice-reader-card.md");
		String artifact = read(artifacts.get(0).getPath());
		assertThat(artifact).contains("## Description:").contains("## Skill Version(s):");
		// Same bytes, not the same words retyped.
		assertThat(run.getStdout()).contains(artifact);
	}

	@Test
	void refusesAnIncompleteContext(@TempDir Path packRoot) {
		copySkillFolder(packRoot);

		ScriptExecutionResult.Success run = succeeded(
				run(packRoot, "render_card.js", contextOf("description_sentence", "output")));

		assertThat(run.getExitCode()).as("a validation failure is exit 3, not a crash").isEqualTo(3);
		assertThat(run.getStderr()).contains("Context validation failed")
			.contains("missing required key: 'description_sentence'")
			.contains("missing required key: 'output'");
		assertThat(run.getArtifacts()).as("nothing rendered, so nothing written").isEmpty();
	}

	@Test
	void cleanCardPassesSubmissionGate(@TempDir Path packRoot) {
		copySkillFolder(packRoot);

		ScriptExecutionResult.Success run = succeeded(run(packRoot, "validate_submission.js", CLEAN_CARD));

		assertThat(run.getExitCode()).as("no markers left").isZero();
		assertThat(run.getStdout()).contains("OK: the card has no unresolved verify/select markers.");
	}

	@Test
	void markedCardFailsSubmissionGate(@TempDir Path packRoot) {
		copySkillFolder(packRoot);

		ScriptExecutionResult.Success run = succeeded(run(packRoot, "validate_submission.js", MARKED_CARD));

		assertThat(run.getExitCode()).as("a reviewer left work undone, which is exit 1").isEqualTo(1);
		// Both marker classes the card carries, named by the class rather than by the
		// comment text, which is what tells the reviewer what to delete.
		assertThat(run.getStderr()).contains("FAIL").contains("[verify-comment]").contains("[verify-style]");
	}

	@Test
	void discoversSignalsFromStagedFiles(@TempDir Path packRoot) throws IOException {
		copySkillFolder(packRoot);
		Path stagedRoot = packRoot.resolve("target-repo");
		Path skillDefinition = stagedRoot.resolve("SKILL.md");
		Files.createDirectories(stagedRoot.resolve("docs"));
		Files.writeString(skillDefinition, """
				---
				name: invoice-reader
				description: Reads an invoice and reports its line items.
				---

				# Invoice Reader

				**Invoice to read**: $ARGUMENTS
				""", StandardCharsets.UTF_8);
		Path docsIndex = stagedRoot.resolve("docs").resolve("index.md");
		Files.writeString(docsIndex, "# Documentation index\n", StandardCharsets.UTF_8);
		String manifest = """
				{
				  "target": "/skills/invoice-reader",
				  "repo_root": "%s",
				  "git": { "describe": "v1.4.0", "last_commit_sha": "0f3c9a1" },
				  "files": [
				    { "path": "SKILL.md", "scope": "skill" },
				    { "path": "docs/index.md", "scope": "repo" }
				  ]
				}
				""".formatted(stagedRoot);

		ScriptExecutionResult.Success run = succeeded(
				run(packRoot, "discover_assets.js", manifest, List.of(skillDefinition, docsIndex)));

		assertThat(run.getExitCode()).isZero();
		assertThat(run.getStdout()).contains("=== STRUCTURED SIGNAL SUMMARY ===")
			.contains("name: invoice-reader")
			.contains("## $ARGUMENTS usage count:");
		// The two appendices come from the skill's own references/, resolved by the
		// sandbox's own-folder read rather than handed in as staged input.
		assertThat(run.getStdout()).contains("STYLE GUIDE EXCERPT")
			.contains("JINJA TEMPLATE EXCERPT")
			.doesNotContain("not found");
	}

	// The Python sorted Path objects compare component by component, so a directory whose
	// name is a prefix
	// of its sibling's comes first. Sorting the same paths as strings reverses that,
	// because "/" sorts
	// below "-" and ".", and nothing else in the report reveals the difference.
	@Test
	void listsSiblingsInTheOrderTheOriginalSortsThem(@TempDir Path packRoot) throws IOException {
		copySkillFolder(packRoot);
		Path stagedRoot = packRoot.resolve("prefix-siblings");
		Files.createDirectories(stagedRoot.resolve("a"));
		Files.createDirectories(stagedRoot.resolve("a-b"));
		Path definition = stagedRoot.resolve("SKILL.md");
		Files.writeString(definition,
				"---\nname: ordering-probe\ndescription: Checks the list order.\n---\n\n# Probe\n",
				StandardCharsets.UTF_8);
		Path shallow = stagedRoot.resolve("a").resolve("notes.md");
		Path sibling = stagedRoot.resolve("a-b").resolve("notes.md");
		Files.writeString(shallow, "alpha\n", StandardCharsets.UTF_8);
		Files.writeString(sibling, "beta\n", StandardCharsets.UTF_8);
		String manifest = """
				{
				  "target": "%1$s",
				  "repo_root": "%1$s",
				  "files": [
				    { "path": "SKILL.md", "scope": "skill" },
				    { "path": "a/notes.md", "scope": "skill" },
				    { "path": "a-b/notes.md", "scope": "skill" }
				  ]
				}
				""".formatted(stagedRoot);

		ScriptExecutionResult.Success run = succeeded(
				run(packRoot, "discover_assets.js", manifest, List.of(definition, shallow, sibling)));

		assertThat(run.getExitCode()).isZero();
		assertThat(run.getStdout()).contains("  - a/notes.md").contains("  - a-b/notes.md");
		assertThat(run.getStdout().indexOf("  - a/notes.md"))
			.as("ordered by path component, the way sorted(Path) orders them, not by character")
			.isLessThan(run.getStdout().indexOf("  - a-b/notes.md"));
	}

	@Test
	void refusesAMissingManifest(@TempDir Path packRoot) {
		copySkillFolder(packRoot);

		ScriptExecutionResult.Success run = succeeded(run(packRoot, "discover_assets.js", ""));

		assertThat(run.getExitCode()).as("no manifest is a usage error, not a crash").isEqualTo(2);
		assertThat(run.getStderr()).contains("Usage:");
	}

	@Test
	void theScriptsStayInsideTheSandbox(@TempDir Path packRoot) {
		copySkillFolder(packRoot);

		ScriptExecutionResult discovery = run(packRoot, "discover_assets.js",
				"{\"target\": \"/skills/invoice-reader\", \"files\": []}");
		ScriptExecutionResult render = run(packRoot, "render_card.js", contextOf());
		ScriptExecutionResult gate = run(packRoot, "validate_submission.js", CLEAN_CARD);

		// A script that reached for require, fs or a host class would come back as a
		// Failure, and a script that outgrew the statement or wall-clock budget as a
		// timed-out one. Three completes is both budgets met and no host reach.
		assertThat(discovery).isInstanceOf(ScriptExecutionResult.Success.class);
		assertThat(render).isInstanceOf(ScriptExecutionResult.Success.class);
		assertThat(gate).isInstanceOf(ScriptExecutionResult.Success.class);
		assertThat(timedOut(discovery) || timedOut(render) || timedOut(gate)).isFalse();
	}

	private ScriptExecutionResult run(Path packRoot, String fileName, String stdin) {
		return run(packRoot, fileName, stdin, List.of());
	}

	private ScriptExecutionResult run(Path packRoot, String fileName, String stdin, List<Path> inputFiles) {
		return this.engine.execute(SkillScriptFixtures.script(packRoot, SKILL_NAME, fileName), List.of(), stdin,
				inputFiles);
	}

	// An exit code, including a deliberate non-zero one, arrives on a Success; a denied
	// host construct or a
	// killed run arrives as a Failure. So narrowing here is what makes the exit-code
	// assertions mean
	// "the script chose this" rather than "the engine refused it".
	private static ScriptExecutionResult.Success succeeded(ScriptExecutionResult result) {
		assertThat(result).as("the engine ran the script rather than denying it")
			.isInstanceOf(ScriptExecutionResult.Success.class);
		return (ScriptExecutionResult.Success) result;
	}

	// The flag is carried by Failure alone, so succeeded() is the bulk of this check and
	// this names the
	// budget rather than the outcome.
	private static boolean timedOut(ScriptExecutionResult result) {
		return (result instanceof ScriptExecutionResult.Failure failure) && failure.getTimedOut();
	}

	// One top-level JSON member per line so contextOf can drop a field without
	// duplicating the object.
	private static List<String> contextMembers() {
		return List.of("\"skill_name\": \"invoice-reader\"", "\"skill_kind\": \"document-processing\"",
				"\"description_sentence\": \"Reads an invoice and reports its line items.\"",
				"\"usage_posture\": \"commercial\"", "\"owner\": { \"kind\": \"nvidia\" }",
				"\"license_identifier\": \"Apache 2.0\"", "\"use_case\": \"Accounts-payable automation\"",
				"\"deployment_geography\": \"Global\"",
				"\"references\": [ { \"label\": \"Source\", \"url\": \"https://github.com/acme/invoices\" } ]",
				"\"output\": { \"types\": [ \"Markdown\" ], \"format\": \"Markdown\", \"parameters\": \"none\","
						+ " \"other_properties\": \"None identified\" }",
				"\"skill_version\": \"1.0.0\"");
	}

	// Omits named top-level fields so a validation failure can be provoked without a
	// second copy of the
	// whole context.
	private static String contextOf(String... omitted) {
		List<String> members = new ArrayList<>(contextMembers());
		members.removeIf((member) -> Arrays.stream(omitted).anyMatch((key) -> member.startsWith("\"" + key + "\"")));
		return "{\n" + String.join(",\n  ", members) + "\n}\n";
	}

	private static String read(Path file) {
		try {
			return Files.readString(file, StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Could not read " + file + ": " + ex.getMessage(), ex);
		}
	}

	// references/ included, the way an installed skill sits on disk — the discovery
	// script reads them through
	// the sandbox, so a partial copy changes what its report prints.
	private static void copySkillFolder(Path packRoot) {
		Path source = skillFolderOnClasspath();
		Path target = packRoot.resolve(SKILL_NAME);
		try (Stream<Path> paths = Files.walk(source)) {
			for (Path file : paths.filter(Files::isRegularFile).toList()) {
				Path destination = target.resolve(source.relativize(file).toString());
				Files.createDirectories(destination.getParent());
				Files.copy(file, destination, StandardCopyOption.REPLACE_EXISTING);
			}
		}
		catch (IOException ex) {
			throw new IllegalStateException(
					"Could not copy '" + SKILL_NAME + "' out of " + RESOURCE_ROOT + ": " + ex.getMessage(), ex);
		}
	}

	private static Path skillFolderOnClasspath() {
		URL root = SkillCardGeneratorScriptsTest.class.getClassLoader().getResource(RESOURCE_ROOT);
		if (root == null) {
			throw new IllegalStateException("'" + RESOURCE_ROOT + "' is not on the test classpath");
		}
		if (!"file".equals(root.getProtocol())) {
			throw new IllegalStateException(RESOURCE_ROOT + " is not an unpacked resource: " + root);
		}
		try {
			return Path.of(root.toURI());
		}
		catch (URISyntaxException ex) {
			throw new IllegalStateException("Unusable resource URL " + root + ": " + ex.getMessage(), ex);
		}
	}

}
