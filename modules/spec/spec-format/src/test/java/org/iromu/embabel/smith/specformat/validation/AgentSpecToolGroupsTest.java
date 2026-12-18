/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.validation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSpecToolGroupsTest {

	private final AgentSpecValidator validator = new AgentSpecValidator();

	// --- a correctly declared group stays clean ------------------------------

	@Test
	void acceptsADeclaredToolGroup(@TempDir Path dir) throws Exception {
		writePack(dir);
		toolGroupsYml(dir, """
				includes:
				  search-tools:
				    description: "Web search for the pack's steps"
				    provider: "brave"
				    tools:
				      - search_web
				      - fetch_page
				excludes:
				  - dangerous_tool
				version: "0.1.0"
				lazyInit: false
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(apartFromRewriteNote(result)).isEmpty();
		assertThat(result.isValid()).isTrue();
	}

	@Test
	void acceptsAToolGroupsFileCarryingNothing(@TempDir Path dir) throws Exception {
		writePack(dir);
		toolGroupsYml(dir, "includes: {}\n");

		assertThat(apartFromRewriteNote(validator.validate(dir))).isEmpty();
		assertThat(validator.validate(dir).isValid()).isTrue();
	}

	// --- keys the format does not implement ----------------------------------

	@Test
	void refusesAnUnknownTopLevelKey(@TempDir Path dir) throws Exception {
		writePack(dir);
		toolGroupsYml(dir, """
				includes:
				  search-tools:
				    tools:
				      - search_web
				includess:
				  typo: {}
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("TOOL_GROUPS_UNKNOWN_KEY");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("includess").contains("includes");
	}

	@Test
	void refusesAnUnknownDeclarationKey(@TempDir Path dir) throws Exception {
		writePack(dir);
		toolGroupsYml(dir, """
				includes:
				  search-tools:
				    tools:
				      - search_web
				    toolset:
				      - not_a_key
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("TOOL_GROUPS_UNKNOWN_KEY");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("search-tools").contains("toolset");
	}

	// --- a group that would answer with nothing ------------------------------

	@Test
	void refusesAGroupWithNoRole(@TempDir Path dir) throws Exception {
		writePack(dir);
		toolGroupsYml(dir, """
				includes:
				  "":
				    tools:
				      - search_web
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("TOOL_GROUPS_GROUP_UNNAMED")).hasSize(1);
	}

	@Test
	void refusesAGroupThatDeclaresNoTools(@TempDir Path dir) throws Exception {
		writePack(dir);
		toolGroupsYml(dir, """
				includes:
				  search-tools:
				    description: "A group with no tools to offer"
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("TOOL_GROUPS_NO_TOOLS");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("search-tools");
	}

	@Test
	void refusesAGroupWhoseToolListIsEmpty(@TempDir Path dir) throws Exception {
		writePack(dir);
		toolGroupsYml(dir, """
				includes:
				  search-tools:
				    tools: []
				""");

		assertThat(validator.validate(dir).issuesWithCode("TOOL_GROUPS_NO_TOOLS")).hasSize(1);
	}

	// --- shapes the runtime cannot register from -----------------------------

	@Test
	void refusesAMalformedFile(@TempDir Path dir) throws Exception {
		writePack(dir);
		toolGroupsYml(dir, "includes: search-tools\n");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("TOOL_GROUPS_MALFORMED");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("includes");
	}

	@Test
	void refusesMalformedValues(@TempDir Path dir) throws Exception {
		writePack(dir);
		toolGroupsYml(dir, """
				includes:
				  search-tools:
				    tools: search_web
				excludes: dangerous_tool
				version: 1
				lazyInit: "false"
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		// tools not a list, excludes not a list, version not a string, lazyInit not a
		// boolean — four malformations, each named.
		assertThat(result.issuesWithCode("TOOL_GROUPS_MALFORMED")).hasSize(4);
	}

	@Test
	void reportsThatAnUnreadableFileCannotBeRead(@TempDir Path dir) throws Exception {
		writePack(dir);
		Files.writeString(dir.resolve("tool-groups.yml"), "includes: [\n  broken\n");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("PARSE_ERROR");
		assertThat(issues).isNotEmpty();
		assertThat(issues.get(0).message()).contains("tool-groups.yml");
	}

	// --- the rewrite note ----------------------------------------------------

	@Test
	void reportsThatAToolGroupsFileWillNotSurviveARewrite(@TempDir Path dir) throws Exception {
		writePack(dir);
		toolGroupsYml(dir, """
				includes:
				  search-tools:
				    tools:
				      - search_web
				""");

		ValidationResult result = validator.validate(dir);

		assertThat(result.issuesWithCode("TOOL_GROUPS_FILE_NOT_PRESERVED_ON_REWRITE")).hasSize(1);
		// The advisory is not a refusal: the pack validates and deploys with the note.
		assertThat(result.isValid()).isTrue();
	}

	@Test
	void saysNothingAboutAToolGroupsFileThePackDoesNotCarry(@TempDir Path dir) throws Exception {
		writePack(dir);

		assertThat(validator.validate(dir).issuesWithCode("TOOL_GROUPS_FILE_NOT_PRESERVED_ON_REWRITE")).isEmpty();
	}

	// --- fixtures ------------------------------------------------------------

	private static void writePack(Path dir) throws IOException {
		new AgentSpecWriter().write(SampleAgentSpecs.singleStep(), dir);
	}

	private static void toolGroupsYml(Path dir, String content) throws IOException {
		Files.writeString(dir.resolve("tool-groups.yml"), content);
	}

	/**
	 * The findings apart from the rewrite note, which any pack carrying the file earns
	 * whatever else it gets right.
	 * @param result the validation outcome
	 * @return the issues left once the rewrite note is set aside
	 */
	private static List<ValidationIssue> apartFromRewriteNote(ValidationResult result) {
		return result.issues()
			.stream()
			.filter((issue) -> !"TOOL_GROUPS_FILE_NOT_PRESERVED_ON_REWRITE".equals(issue.code()))
			.toList();
	}

}
