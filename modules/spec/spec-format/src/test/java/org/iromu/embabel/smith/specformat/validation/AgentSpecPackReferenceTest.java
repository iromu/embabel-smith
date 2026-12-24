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
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.ReferenceSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSpecPackReferenceTest {

	private final AgentSpecValidator validator = new AgentSpecValidator();

	/** The name the document reference below declares, as a step would name it. */
	private static final String DOC = "domain-guide";

	// --- a correctly declared reference stays clean ---------------------------

	@Test
	void acceptsADocumentReferenceThatExists(@TempDir Path dir) throws Exception {
		write(packDeclaring(List.of(new ReferenceSpec(DOC, "document", "references/domain.md", null, null))), dir);
		Files.createDirectories(dir.resolve("references"));
		Files.writeString(dir.resolve("references/domain.md"), "# The guide\n");

		ValidationResult result = validator.validate(dir);

		assertThat(result.issues()).isEmpty();
		assertThat(result.isValid()).isTrue();
	}

	@Test
	void acceptsADirectoryAndABriefReference(@TempDir Path dir) throws Exception {
		// A brief is literal text, so it is the one kind with no path to check — refusing
		// it for lacking one would be the check over-firing.
		write(packDeclaring(List.of(new ReferenceSpec("notes-dir", "directory", "notes", null, null),
				new ReferenceSpec("run-brief", "brief", null, null, null))), dir);
		Files.createDirectories(dir.resolve("notes"));

		assertThat(validator.validate(dir).issues()).isEmpty();
	}

	@Test
	void acceptsTwoStepsDeclaringOneReferenceIdentically(@TempDir Path dir) throws Exception {
		// The same declaration in two steps is one reference the runtime constructs once;
		// only a declaration that differs is a conflict.
		write(packWithSteps(List.of(new ReferenceSpec(DOC, "brief", null, null, null)),
				List.of(new ReferenceSpec(DOC, "brief", null, null, null))), dir);

		assertThat(validator.validate(dir).issuesWithCode("REFERENCE_CONFLICT")).isEmpty();
		assertThat(validator.validate(dir).isValid()).isTrue();
	}

	@Test
	void refusesTwoStepsDeclaringOneReferenceDifferently(@TempDir Path dir) throws Exception {
		// The runtime would construct both and let one overwrite the other in a plain
		// map put, so the pack is refused for the conflict rather than for whichever
		// shape the deploy happened to pick.
		write(packWithSteps(List.of(new ReferenceSpec(DOC, "brief", null, null, null)),
				List.of(new ReferenceSpec(DOC, "document", "references/domain.md", null, null))), dir);

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("REFERENCE_CONFLICT");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains(DOC);
	}

	@Test
	void acceptsANameFormEntryThatASiblingStepsDeclarationAnswers(@TempDir Path dir) throws Exception {
		// Declarations are pack-scoped: a step may ask for a name by bare name even when
		// the declaration sits in a sibling step, the way it sat in the pack's old
		// references file.
		write(packWithSteps(List.of(new ReferenceSpec(DOC, "brief", null, null, null)), List.of(ReferenceSpec.of(DOC))),
				dir);

		assertThat(validator.validate(dir).issuesWithCode("DANGLING_REFERENCE")).isEmpty();
		assertThat(validator.validate(dir).isValid()).isTrue();
	}

	// --- a kind the runtime cannot construct ----------------------------------

	@Test
	void refusesAReferenceKindTheRuntimeCannotConstruct(@TempDir Path dir) throws Exception {
		write(packDeclaring(List.of(new ReferenceSpec(DOC, "webhook", "references/domain.md", null, null))), dir);

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("REFERENCE_UNKNOWN_KIND");
		assertThat(issues).hasSize(1);
		// The kind is named, as are the kinds that would be accepted, so the author does
		// not have to go looking for the vocabulary.
		assertThat(issues.get(0).message()).contains("webhook").contains("document").contains(DOC);
	}

	// --- the scripts switch -------------------------------------------------

	@Test
	void acceptsScriptsOnASkillsReference(@TempDir Path dir) throws Exception {
		// The one switch a declaration may add on top of a kind. It names no class and no
		// property, only which shape of the folder the declaration already gave the
		// runtime should build, so a pack asking for it is what the format allows rather
		// than something to warn about.
		write(packDeclaring(List.of(new ReferenceSpec("running", "skills", "carried-skills", true, null))), dir);
		Files.createDirectories(dir.resolve("carried-skills"));

		ValidationResult result = validator.validate(dir);

		assertThat(result.issues()).isEmpty();
		assertThat(result.issuesWithCode("REFERENCE_SCRIPTS_UNSUPPORTED")).isEmpty();
		assertThat(result.isValid()).isTrue();
	}

	@Test
	void refusesScriptsOnAKindThatHandsOutNoScriptTool(@TempDir Path dir) throws Exception {
		// A directory reference has file tools and no script tool, so the switch would
		// read as a capability the pack configured while doing nothing — the one failure
		// mode the format's invariants exist to prevent.
		write(packDeclaring(List.of(new ReferenceSpec("notes-dir", "directory", "notes", true, null))), dir);
		Files.createDirectories(dir.resolve("notes"));

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("REFERENCE_SCRIPTS_UNSUPPORTED");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("notes-dir").contains("directory").contains("scripts");
	}

	// --- the unfolding switch -----------------------------------------------

	@Test
	void acceptsUnfoldingOnAReferenceThatListsTools(@TempDir Path dir) throws Exception {
		// The second switch a declaration may add, and the same argument for it: it names
		// no class and no property, only the form the reference the declaration already
		// gave the runtime is offered in. A directory lists file tools, so a facade
		// standing in place of that listing is a thing the runtime can do.
		write(packDeclaring(List.of(new ReferenceSpec("notes-dir", "directory", "notes", null, true))), dir);
		Files.createDirectories(dir.resolve("notes"));

		ValidationResult result = validator.validate(dir);

		assertThat(result.issues()).isEmpty();
		assertThat(result.issuesWithCode("REFERENCE_UNFOLDING_UNSUPPORTED")).isEmpty();
		assertThat(result.isValid()).isTrue();
	}

	@Test
	void refusesUnfoldingOnAReferenceThatListsNoTools(@TempDir Path dir) throws Exception {
		// A brief contributes its text and lists nothing, so a facade over it would list
		// nothing either and the step would be left unable to reach the reference it was
		// given — the switch read as a control that was configured while doing nothing.
		write(packDeclaring(List.of(new ReferenceSpec("run-brief", "brief", null, null, true))), dir);

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("REFERENCE_UNFOLDING_UNSUPPORTED");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("run-brief").contains("brief").contains("unfolding");
	}

	@Test
	void refusesUnfoldingOnADocumentThatListsNoToolsEither(@TempDir Path dir) throws Exception {
		// The kind the path check accepts and the tool check refuses, which is why they
		// are two sets rather than one: a document needs a file to exist and still hands
		// out no tool, so a facade over it would stand in place of a listing that never
		// existed. Naming it here rather than leaving it to the runtime's note is the
		// point — the declaration reads as a control that was configured while doing
		// nothing.
		write(packDeclaring(List.of(new ReferenceSpec(DOC, "document", "references/domain.md", null, true))), dir);
		Files.createDirectories(dir.resolve("references"));
		Files.writeString(dir.resolve("references/domain.md"), "# The guide\n");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("REFERENCE_UNFOLDING_UNSUPPORTED");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains(DOC).contains("document").contains("unfolding");
	}

	// --- a backing path that is gone ------------------------------------------

	@Test
	void refusesAReferenceWhoseBackingPathIsGone(@TempDir Path dir) throws Exception {
		write(packDeclaring(List.of(new ReferenceSpec(DOC, "document", "references/domain.md", null, null))), dir);

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("REFERENCE_MISSING_PATH");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("references/domain.md").contains(DOC);
	}

	@Test
	void refusesADirectoryReferencePointingAtAFile(@TempDir Path dir) throws Exception {
		// The path exists, so a bare existence check would pass this one: a directory
		// kind needs a directory, because that is the shape the runtime constructs.
		write(packDeclaring(List.of(new ReferenceSpec("notes-dir", "directory", "notes", null, null))), dir);
		Files.createDirectories(dir.resolve("references"));
		Files.writeString(dir.resolve("notes"), "not a directory\n");

		assertThat(validator.validate(dir).issuesWithCode("REFERENCE_MISSING_PATH")).hasSize(1);
	}

	@Test
	void refusesAPathBackedReferenceThatDeclinesNoPath(@TempDir Path dir) throws Exception {
		write(packDeclaring(List.of(new ReferenceSpec(DOC, "document", null, null, null))), dir);

		assertThat(validator.validate(dir).issuesWithCode("REFERENCE_MISSING_PATH")).hasSize(1);
	}

	// --- names that sanitize to one prefix ------------------------------------

	@Test
	void refusesTwoNamesThatSanitizeToOneToolPrefix(@TempDir Path dir) throws Exception {
		// The platform's prefix is the name with every non-alphanumeric character
		// replaced
		// and lowercased, so these two are one prefix and one reference's tools would
		// overwrite the other's in a plain map put.
		write(packDeclaring(List.of(new ReferenceSpec("repo-notes", "brief", null, null, null),
				new ReferenceSpec("repo.notes", "brief", null, null, null))), dir);

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("REFERENCE_PREFIX_COLLISION");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("repo-notes").contains("repo.notes").contains("repo_notes");
	}

	@Test
	void refusesAReferenceNameThatCollidesWithACarriedSkill(@TempDir Path dir) throws Exception {
		write(packDeclaring(List.of(new ReferenceSpec("repo.notes", "brief", null, null, null))), dir);
		skill(dir.resolve("skills"), "repo-notes");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("REFERENCE_PREFIX_COLLISION");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("skill 'repo-notes'").contains("repo.notes");
	}

	@Test
	void refusesAReferenceNameThatCannotBecomeAPrefixAtAll(@TempDir Path dir) throws Exception {
		write(packDeclaring(List.of(new ReferenceSpec("--", "brief", null, null, null))), dir);

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("REFERENCE_UNUSABLE_NAME")).hasSize(1);
	}

	// --- a declared name that nothing carries -------------------------------

	@Test
	void stillRefusesAStepNamingSomethingNeitherSkillsNorDeclarationsDeclare(@TempDir Path dir) throws Exception {
		write(packDeclaring(List.of(new ReferenceSpec(DOC, "brief", null, null, null), ReferenceSpec.of("typo-guide"))),
				dir);

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("DANGLING_REFERENCE");
		assertThat(issues).hasSize(1);
		// What the pack does carry is named, so the reader sees the near miss.
		assertThat(issues).allMatch((i) -> i.message().contains(DOC) && i.message().contains("typo-guide"));
	}

	@Test
	void namesTheDeclaredReferenceInWhatAPackCarries(@TempDir Path dir) throws Exception {
		write(packDeclaring(List.of(new ReferenceSpec(DOC, "brief", null, null, null), ReferenceSpec.of("ghost"))),
				dir);

		ValidationResult result = validator.validate(dir);

		List<ValidationIssue> issues = result.issuesWithCode("DANGLING_REFERENCE");
		assertThat(issues).hasSize(1);
		assertThat(issues).allMatch((i) -> i.message().contains("it carries ('" + DOC + "')"));
	}

	@Test
	void namesTheCarriedSkillInWhatAPackCarries(@TempDir Path dir) throws Exception {
		write(packDeclaring(List.of(ReferenceSpec.of("ghost"))), dir);
		skill(dir.resolve("skills"), "repo-notes");

		ValidationResult result = validator.validate(dir);

		List<ValidationIssue> issues = result.issuesWithCode("DANGLING_REFERENCE");
		assertThat(issues).hasSize(1);
		assertThat(issues).allMatch((i) -> i.message().contains("it carries ('repo-notes')"));
	}

	// --- a goal that declares references --------------------------------------

	@Test
	void reportsAReferencesDeclarationOnAGoalAsInertAndStillValidatesThePack(@TempDir Path dir) throws Exception {
		// Upstream's GoalSpec carries no references field and a goal contributes no model
		// call of its own, so the declaration is ignored rather than wrong: refusing the
		// pack for it would be the check over-firing. What the check buys is the
		// statement.
		write(packDeclaring(List.of()), dir);
		appendToGoal(dir, "references:\n  - " + DOC + "\n");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).as(() -> result.issues().toString()).isTrue();
		List<ValidationIssue> issues = result.issuesWithCode("REFERENCES_INERT_ON_GOAL");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("references").contains("ignored");
		assertThat(issues.get(0).location()).isEqualTo("goal.yml");
		assertThat(issues.get(0).severity()).isEqualTo(ValidationIssue.Severity.ADVISORY);
	}

	@Test
	void reportsNothingOnAGoalThatDeclaresNoReferences(@TempDir Path dir) throws Exception {
		// The other direction: a goal written the way the format means it is silent, so
		// the advisory above cannot be a constant.
		write(packDeclaring(List.of()), dir);

		assertThat(validator.validate(dir).issuesWithCode("REFERENCES_INERT_ON_GOAL")).isEmpty();
	}

	@Test
	void reportsAnActionOnlyKeyOnAGoalAsInert(@TempDir Path dir) throws Exception {
		write(packDeclaring(List.of()), dir);
		appendToGoal(dir, "toolGroups:\n  - file\n");

		ValidationResult result = validator.validate(dir);

		assertThat(result.isValid()).as(() -> result.issues().toString()).isTrue();
		assertThat(result.issuesWithCode("KEY_INERT_ON_GOAL")).hasSize(1);
	}

	// --- the prefix itself ---------------------------------------------------

	@Test
	void sanitizesAReferenceNameTheWayThePlatformDoes() {
		assertThat(AgentSpecValidator.toolPrefix("repo-notes")).isEqualTo("repo_notes");
		assertThat(AgentSpecValidator.toolPrefix("Repo.Notes")).isEqualTo("repo_notes");
		assertThat(AgentSpecValidator.toolPrefix("repo notes")).isEqualTo("repo_notes");
	}

	// --- fixtures ------------------------------------------------------------

	private static void write(AgentSpec pack, Path dir) throws IOException {
		new AgentSpecWriter().write(pack, dir);
	}

	/**
	 * Adds keys to the goal file as written. The writer emits one YAML document, so an
	 * append lands in that document — which is what the runtime's verbatim staging hands
	 * the upstream reader.
	 */
	private static void appendToGoal(Path dir, String lines) throws IOException {
		Files.writeString(dir.resolve("goal.yml"), Files.readString(dir.resolve("goal.yml")) + lines);
	}

	private static void skill(Path skillsDir, String name) throws IOException {
		Path folder = skillsDir.resolve(name);
		Files.createDirectories(folder);
		Files.writeString(folder.resolve("SKILL.md"),
				"---\nname: " + name + "\ndescription: What the skill does\n---\n\nDo the thing.\n");
	}

	/**
	 * A pack whose first step declares the given references and whose second declares
	 * none.
	 */
	private static AgentSpec packDeclaring(List<ReferenceSpec> declarations) {
		return packWithSteps(declarations, List.of());
	}

	private static AgentSpec packWithSteps(List<ReferenceSpec> first, List<ReferenceSpec> second) {
		GoalStepSpec goal = new GoalStepSpec("goal", "workDone", "The work is done",
				SampleAgentSpecs.BACKGROUND_MESSAGE, true);
		return new AgentSpec(new AgentSpecManifest("references-demo", "1.0.0"), goal,
				List.of(step("noteItDown", first), step("spellCheck", second)), List.of());
	}

	private static ActionStepSpec step(String name, List<ReferenceSpec> references) {
		return new ActionStepSpec(ActionStepSpec.STEP_TYPE, name, "Do the thing", List.of(SampleAgentSpecs.USER_INPUT),
				SampleAgentSpecs.BACKGROUND_MESSAGE, "Work on: {{userInput.content}}", null, null, null, null, null,
				null, null, references);
	}

}
