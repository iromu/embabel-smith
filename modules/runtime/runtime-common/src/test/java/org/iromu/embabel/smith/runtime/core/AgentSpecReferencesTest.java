/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.embabel.agent.api.reference.LlmReference;
import com.embabel.agent.core.DataDictionary;
import com.embabel.agent.domain.io.UserInput;
import com.embabel.agent.skills.script.ProcessSkillScriptExecutionEngine;
import com.embabel.agent.skills.script.ScriptTool;
import com.embabel.agent.spec.model.StepSpecContext;
import org.iromu.embabel.smith.specformat.model.ReferenceSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSpecReferencesTest {

	@TempDir
	Path tmp;

	@Test
	void aDirectoryReferenceArrivesWithItsDescriptionItsNotesAndItsPrefixedTools() throws IOException {
		AgentSpecReferences refs = AgentSpecReferences.at(specDir(), "survey",
				List.of(new ReferenceSpec("docs", "directory", "docs", null, null)), Set.of(), null);

		LlmReference docs = refs.carried().get("docs");
		assertThat(docs).as("the declared directory reference").isNotNull();
		assertThat(docs.getName()).isEqualTo("docs");
		assertThat(docs.toolPrefix()).isEqualTo("docs");
		// The three things a reference can give a call, each read off the value itself.
		assertThat(docs.getDescription()).contains("docs");
		assertThat(docs.contribution()).contains("Reference: docs").contains("Description:").contains("Notes:");
		assertThat(docs.notes()).contains("read-only");
		assertThat(listed(docs)).contains("docs_readFile", "docs_listFiles", "docs_findFiles");
		assertThat(listed(docs)).allMatch((name) -> name.startsWith("docs_"));
	}

	@Test
	void theDirectoryReferenceAStepIsGivenIsTheOneCarriedUnderItsName() throws IOException {
		List<ReferenceSpec> declarations = List.of(new ReferenceSpec("docs", "directory", "docs", null, null));
		AgentSpecReferences refs = AgentSpecReferences.at(specDir(), "survey", declarations, Set.of(), null);
		StepSpecContext context = new StepSpecContext("embabel-smith-spec-scope",
				DataDictionary.fromClasses("test", UserInput.class), List.of(), List.of(), List.of());

		StepSpecContext carried = ReferenceAwareStepSpecRepository.carrying(context, refs.references());

		assertThat(carried.getAvailableReferences()).extracting(LlmReference::getName).containsExactly("docs");
		// Not a copy of it: the object in the context is the one whose tools and notes a
		// step is given, so what the test above reads off the value is what the call
		// gets.
		assertThat(carried.getAvailableReferences().get(0)).isSameAs(refs.carried().get("docs"));
	}

	@Test
	void aDocumentReferenceBringsTheFileIntoTheNotes() throws IOException {
		AgentSpecReferences refs = AgentSpecReferences.at(specDir(), "survey",
				List.of(new ReferenceSpec("domain-guide", "document", "notes/domain.md", null, null)), Set.of(), null);

		LlmReference document = refs.carried().get("domain-guide");
		assertThat(document).isNotNull();
		assertThat(document.toolPrefix()).isEqualTo("domain_guide");
		assertThat(document.notes()).contains("Domain of the survey spec");
		// A document says its content rather than offering tools to go and get it.
		assertThat(listed(document)).isEmpty();
	}

	@Test
	void aBriefReferenceHoldsItsTextAndAPathlessOneSaysItSaysNothing() throws IOException {
		AgentSpecReferences withText = AgentSpecReferences.at(specDir(), "survey",
				List.of(new ReferenceSpec("house-style", "brief", "briefs/style.md", null, null)), Set.of(), null);
		AgentSpecReferences withoutPath = AgentSpecReferences.at(specDir(), "survey",
				List.of(new ReferenceSpec("house-style", "brief", null, null, null)), Set.of(), null);

		assertThat(withText.carried().get("house-style").notes()).contains("Answer in one sentence.");
		assertThat(withText.notes()).noneMatch((line) -> line.contains("contributes no text"));
		assertThat(withoutPath.carried()).containsKey("house-style");
		assertThat(withoutPath.notes()).anyMatch((line) -> line.contains("contributes no text"));
	}

	@Test
	void aSkillsEntryBecomesAContainerWhoseToolsAreItsOwn() throws IOException {
		AgentSpecReferences refs = AgentSpecReferences.at(specDir(), "survey",
				List.of(new ReferenceSpec("extra-skills", "skills", "extra", null, null)), Set.of(), null);

		assertThat(listed(refs.carried().get("extra-skills"))).contains("extra_skills_activate",
				"extra_skills_readResource");
		assertThat(refs.carried().get("extra-skills").notes()).contains("extra-style");
	}

	@Test
	void oneFolderDeclaredTwiceHandsItsScriptsToTheEntryThatAskedAndNotToTheOther() throws IOException {
		Path specDir = specDir();
		List<ReferenceSpec> declarations = List.of(new ReferenceSpec("extra-skills", "skills", "extra", null, null),
				new ReferenceSpec("extra-skills-running", "skills", "extra", true, null));
		Path scripts = Files.createDirectories(specDir.resolve("extra/extra-style/scripts"));
		Files.writeString(scripts.resolve("map.sh"), "#!/bin/bash\necho mapped\n");
		scripts.resolve("map.sh").toFile().setExecutable(true);

		// The engine is on for both declarations, so the only thing that separates them
		// is the switch — which is the pair 6.3 exists to make declarable.
		AgentSpecReferences refs = AgentSpecReferences.at(specDir, "survey", declarations, Set.of(),
				ProcessSkillScriptExecutionEngine.confinedTo(specDir.toString()));

		assertThat(refs.scriptsAskedFor()).as("only the entry that wrote the switch asked")
			.containsExactly("extra-skills-running");
		assertThat(scriptTools(refs.carried().get("extra-skills-running")))
			.as("the entry that asked hands out the script")
			.isNotEmpty();
		assertThat(scriptTools(refs.carried().get("extra-skills")))
			.as("the plain entry is the reading shape, engine or not")
			.isEmpty();
	}

	@Test
	void askingForScriptsOnAKindThatHandsOutNoneIsNamedRatherThanIgnored() throws IOException {
		AgentSpecReferences refs = AgentSpecReferences.at(specDir(), "survey",
				List.of(new ReferenceSpec("domain-guide", "directory", "notes", true, null)), Set.of(), null);

		// The reference is still carried — it is the switch that means nothing here, not
		// the folder — so the spec author learns that from the run rather than from a
		// missing script tool they were never told to expect.
		assertThat(refs.carried()).containsKey("domain-guide");
		assertThat(refs.scriptsAskedFor()).isEmpty();
		assertThat(refs.notes()).anyMatch((line) -> line.contains("asks for scripts") && line.contains("directory"));
	}

	@Test
	void anEntryAskingToBeUnfoldedIsOfferedBehindTheFacadeWithoutAnyoneElseAsking() throws IOException {
		Path specDir = specDir();
		List<ReferenceSpec> declarations = List.of(new ReferenceSpec("docs", "directory", "docs", null, null),
				new ReferenceSpec("notes", "directory", "notes", null, true));

		// Nothing is passed to at() asking for a facade, so the only thing that could
		// hide
		// a reference is the declaration itself — which is what the switch buys: the
		// request travels with the spec rather than with whoever happens to be deploying
		// it that run.
		AgentSpecReferences refs = AgentSpecReferences.at(specDir, "survey", declarations, Set.of(), null);

		assertThat(refs.forms()).containsEntry("notes", AgentSpecReferences.FACADE);
		assertThat(refs.forms()).containsEntry("docs", AgentSpecReferences.DIRECT);
		assertThat(listed(refs.carried().get("notes"))).as("one tool where the folder lists several")
			.containsExactly("notes");
		assertThat(listed(refs.carried().get("docs"))).hasSizeGreaterThan(1);
	}

	@Test
	void theSpecAndTheCallerAnswerOneQuestionAboutWhichReferencesToHide() throws IOException {
		Path specDir = specDir();
		List<ReferenceSpec> declarations = List.of(new ReferenceSpec("docs", "directory", "docs", null, null),
				new ReferenceSpec("notes", "directory", "notes", null, true));

		// The caller names docs, the declaration names notes, and neither answer cancels
		// the other: a request that expires with the run and a request written into the
		// spec are the same request, so an entry asking is not a veto against the caller.
		Map<String, String> forms = AgentSpecReferences.at(specDir, "survey", declarations, Set.of("docs"), null)
			.forms();

		assertThat(forms).containsEntry("docs", AgentSpecReferences.FACADE)
			.containsEntry("notes", AgentSpecReferences.FACADE);
	}

	@Test
	void anEntryAskingToBeUnfoldedThatListsNoToolsIsSaidRatherThanDone() throws IOException {
		AgentSpecReferences refs = AgentSpecReferences.at(specDir(), "survey",
				List.of(new ReferenceSpec("house-style", "brief", "briefs/style.md", null, true)), Set.of(), null);

		// The same shape as the caller asking: a facade over a brief would list nothing
		// at all, so the entry stays listed directly and the author is told why rather
		// than finding the reference unreachable.
		assertThat(refs.forms()).containsEntry("house-style", AgentSpecReferences.DIRECT);
		assertThat(refs.notes()).anyMatch((line) -> line.contains("no tools to hide"));
	}

	@Test
	void aKindWithNoRecipeIsRefusedAndNamedRatherThanBuiltByGuesswork() throws IOException {
		AgentSpecReferences refs = AgentSpecReferences.at(specDir(), "survey", List.of(new ReferenceSpec("page",
				"com.embabel.agent.api.reference.WebPage", "https://example.org", null, null)), Set.of(), null);

		assertThat(refs.carried()).as("nothing carried by a kind with no arm in the switch").isEmpty();
		// Named, and with the kinds that do work, so the spec author is not left to
		// guess which four the runtime can build. The platform does ship the class named
		// here; refusing it is the point, not an absence of it.
		assertThat(refs.notes()).anyMatch((line) -> line.contains("kind 'com.embabel.agent.api.reference.WebPage'")
				&& line.contains("directory") && line.contains("brief"));
	}

	@Test
	void aDeclaredPathThatIsNotThereIsRefusedAndNamed() throws IOException {
		AgentSpecReferences missingFolder = AgentSpecReferences.at(specDir(), "survey",
				List.of(new ReferenceSpec("docs", "directory", "nowhere", null, null)), Set.of(), null);
		AgentSpecReferences fileWhereFolderExpected = AgentSpecReferences.at(specDir(), "survey",
				List.of(new ReferenceSpec("docs", "directory", "notes/domain.md", null, null)), Set.of(), null);
		AgentSpecReferences folderWhereFileExpected = AgentSpecReferences.at(specDir(), "survey",
				List.of(new ReferenceSpec("doc", "document", "docs", null, null)), Set.of(), null);

		assertThat(missingFolder.carried()).isEmpty();
		assertThat(missingFolder.notes()).anyMatch((line) -> line.contains("points at 'nowhere'"));
		assertThat(fileWhereFolderExpected.carried()).isEmpty();
		assertThat(fileWhereFolderExpected.notes()).anyMatch((line) -> line.contains("points at 'notes/domain.md'"));
		assertThat(folderWhereFileExpected.carried()).isEmpty();
		assertThat(folderWhereFileExpected.notes()).anyMatch((line) -> line.contains("points at 'docs'"));
	}

	@Test
	void twoNamesThatSanitizeToTheSameToolPrefixCarryOnlyTheFirst() throws IOException {
		AgentSpecReferences refs = AgentSpecReferences.at(specDir(), "survey",
				List.of(new ReferenceSpec("repo-notes", "directory", "docs", null, null),
						new ReferenceSpec("repo.notes", "directory", "notes", null, null)),
				Set.of(), null);

		assertThat(refs.carried()).containsOnlyKeys("repo-notes");
		assertThat(refs.notes()).anyMatch(
				(line) -> line.contains("repo.notes") && line.contains("repo-notes") && line.contains("repo_notes"));
		// The prefix arithmetic is the platform's, so the second name's tools would have
		// overwritten the first's rather than sitting beside them.
		assertThat(listed(refs.carried().get("repo-notes"))).allMatch((name) -> name.startsWith("repo_notes_"));
	}

	@Test
	void aSpecThatDeclaresNothingCarriesExactlyWhatItsSkillFoldersCarry() throws IOException {
		Path specDir = specDir();
		Files.createDirectories(specDir.resolve("skills/own-skill"));
		Files.writeString(specDir.resolve("skills/own-skill/SKILL.md"),
				"---\nname: own-skill\ndescription: A skill for the test\n---\n\nRead these paths.\n");

		AgentSpecReferences refs = AgentSpecReferences.at(specDir, "survey");
		AgentSpecSkills skills = AgentSpecSkills.at(specDir, "survey");

		assertThat(refs.carried().keySet()).isEqualTo(skills.carried().keySet());
		// The container, named as AgentSpecSkills names it. Compared by name rather than
		// by
		// object: two reads of the same folder build Skills values that are not equal to
		// each other, because the value carries its loaders.
		assertThat(refs.references()).extracting(LlmReference::getName).containsExactly("survey-skills");
		// The unchanged case is silent: a spec carrying only skill folders adds no line
		// about declarations it never made.
		assertThat(refs.notes()).containsExactlyElementsOf(skills.notes());
		assertThat(refs.forms().values()).containsOnly(AgentSpecReferences.DIRECT);
	}

	@Test
	void theFacadeListsOneToolWhereTheDirectFormListsTheWholeSurface() throws IOException {
		Path specDir = specDir();
		List<ReferenceSpec> declarations = List.of(new ReferenceSpec("docs", "directory", "docs", null, null));

		List<String> direct = listed(
				AgentSpecReferences.at(specDir, "survey", declarations, Set.of(), null).carried().get("docs"));
		List<String> facade = listed(
				AgentSpecReferences.at(specDir, "survey", declarations, Set.of("docs"), null).carried().get("docs"));

		assertThat(direct).hasSizeGreaterThan(1);
		assertThat(facade).containsExactly("docs");
		// What the facade hides is exactly what the direct form lists, so the two forms
		// differ in the listing and in nothing else a step could notice.
		assertThat(facade).doesNotContainAnyElementsOf(direct);
		LlmReference directRef = AgentSpecReferences.at(specDir, "survey", declarations, Set.of(), null)
			.carried()
			.get("docs");
		LlmReference facadeRef = AgentSpecReferences.at(specDir, "survey", declarations, Set.of("docs"), null)
			.carried()
			.get("docs");
		assertThat(facadeRef.contribution()).isEqualTo(directRef.contribution());
		assertThat(facadeRef.notes()).isEqualTo(directRef.notes());
	}

	@Test
	void theFormEachReferenceWasOfferedInIsStatedAndDefaultsToDirect() throws IOException {
		Path specDir = specDir();
		List<ReferenceSpec> declarations = List.of(new ReferenceSpec("docs", "directory", "docs", null, null),
				new ReferenceSpec("notes", "directory", "notes", null, null));

		assertThat(AgentSpecReferences.at(specDir, "survey", declarations, Set.of(), null).forms())
			.containsExactlyInAnyOrderEntriesOf(
					Map.of("docs", AgentSpecReferences.DIRECT, "notes", AgentSpecReferences.DIRECT));
		Map<String, String> forms = AgentSpecReferences.at(specDir, "survey", declarations, Set.of("docs"), null)
			.forms();
		assertThat(forms).containsEntry("docs", AgentSpecReferences.FACADE)
			.containsEntry("notes", AgentSpecReferences.DIRECT);
		assertThat(AgentSpecReferences.at(specDir, "survey", declarations, Set.of("docs"), null).notes())
			.anyMatch((line) -> line.contains("docs") && line.contains("unfolding facade"));
	}

	@Test
	void unfoldingSomethingThatWouldHideNothingIsSaidRatherThanDone() throws IOException {
		Path specDir = specDir();
		List<ReferenceSpec> declarations = List
			.of(new ReferenceSpec("house-style", "brief", "briefs/style.md", null, null));

		AgentSpecReferences refs = AgentSpecReferences.at(specDir, "survey", declarations, Set.of("house-style"), null);

		// A brief offers no tools, so a facade over it would list nothing at all and the
		// step would be left unable to reach the reference it was given.
		assertThat(refs.forms()).containsEntry("house-style", AgentSpecReferences.DIRECT);
		assertThat(refs.notes()).anyMatch((line) -> line.contains("no tools to hide"));
	}

	@Test
	void unfoldingANameTheSpecCarriesNothingForIsReported() throws IOException {
		AgentSpecReferences refs = AgentSpecReferences.at(specDir(), "survey",
				List.of(new ReferenceSpec("docs", "directory", "docs", null, null)), Set.of("typo"), null);

		assertThat(refs.forms()).containsEntry("docs", AgentSpecReferences.DIRECT);
		assertThat(refs.notes()).anyMatch((line) -> line.contains("typo"));
	}

	private static List<String> listed(LlmReference reference) {
		return LlmReference.prefixedTools(reference).stream().map((tool) -> tool.getDefinition().getName()).toList();
	}

	private static List<String> scriptTools(LlmReference reference) {
		return reference.tools()
			.stream()
			.filter(ScriptTool.class::isInstance)
			.map((tool) -> tool.getDefinition().getName())
			.toList();
	}

	private Path specDir() throws IOException {
		Path specDir = Files.createTempDirectory(this.tmp, "spec-");
		Files.createDirectories(specDir.resolve("docs"));
		Files.writeString(specDir.resolve("docs/readme.md"), "The docs folder.\n");
		Files.createDirectories(specDir.resolve("notes"));
		Files.writeString(specDir.resolve("notes/domain.md"), "Domain of the survey spec\n");
		Files.createDirectories(specDir.resolve("briefs"));
		Files.writeString(specDir.resolve("briefs/style.md"), "Answer in one sentence.\n");
		Files.createDirectories(specDir.resolve("extra/extra-style"));
		Files.writeString(specDir.resolve("extra/extra-style/SKILL.md"),
				"---\nname: extra-style\ndescription: A skill for the test\n---\n\nAnswer in one sentence.\n");
		Files.createDirectories(specDir.resolve("steps"));
		Files.writeString(specDir.resolve("manifest.yml"), "name: survey\nversion: 0.1.0\n");
		return specDir;
	}

}
