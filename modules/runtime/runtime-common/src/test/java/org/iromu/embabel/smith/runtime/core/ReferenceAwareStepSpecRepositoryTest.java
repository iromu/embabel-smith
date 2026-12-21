/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.embabel.agent.api.reference.LlmReference;
import com.embabel.agent.core.Action;
import com.embabel.agent.core.DataDictionary;
import com.embabel.agent.domain.io.UserInput;
import com.embabel.agent.spec.model.StepSpec;
import com.embabel.agent.spec.model.StepSpecContext;
import com.embabel.agent.spec.persistence.StepSpecRepository;
import com.embabel.agent.spec.yml.YmlStepSpecRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class ReferenceAwareStepSpecRepositoryTest {

	@TempDir
	Path tmp;

	@Test
	void theContextHandedToTheStepCarriesTheReferenceThatHoldsItsDeclaration() throws IOException {
		PackSkills skills = PackSkills.at(pack("repo-map"), "survey");
		ReferenceAwareStepSpecRepository repository = repository("repo-map");

		assertThat(repository.findAll()).isNotEmpty();
		List<LlmReference> attached = skills.references();
		StepSpecContext context = context();

		StepSpecContext carried = ReferenceAwareStepSpecRepository.carrying(context, attached);

		assertThat(carried.getAvailableReferences()).extracting(LlmReference::getName).containsExactly("survey-skills");
		// Everything the scope builder put there survives the copy.
		assertThat(carried.getName()).isEqualTo(context.getName());
		assertThat(carried.getDataDictionary()).isSameAs(context.getDataDictionary());
		assertThat(carried.getToolGroups()).isEqualTo(context.getToolGroups());
		assertThat(carried.getTools()).isEqualTo(context.getTools());
	}

	@Test
	void aStepDeclaringNothingIsHandedTheContextItWasGivenUnchanged() throws IOException {
		StepSpecContext context = context();

		assertThat(ReferenceAwareStepSpecRepository.carrying(context, List.of())).isSameAs(context);
	}

	@Test
	void theDelegateIsAskedForEveryReadAndNothingIsDroppedOnTheWayOut() throws IOException {
		RecordingDelegate delegate = new RecordingDelegate(
				new YmlStepSpecRepository(steps(names("repo-map")).toString(), List.of()));
		new ReferenceAwareStepSpecRepository(delegate, Map.of("locate", PackReferences.at(pack("repo-map"), "survey")))
			.findAll();

		assertThat(delegate.findAllCalls).isEqualTo(1);
	}

	@Test
	void aDeclarationThePackDoesNotCarryIsNamedRatherThanSkipped() throws IOException {
		ReferenceAwareStepSpecRepository repository = repository("typo-map");
		repository.findAll();

		assertThat(repository.unresolved())
			.containsExactly("step 'locate' declares reference 'typo-map' that neither its definition's skills nor"
					+ " its references file carries");
		// Nothing attached, so the step is emitted as authored rather than rewritten to
		// name a container that holds nothing.
		assertThat(repository.attached()).isEmpty();
	}

	@Test
	void aDeclarationThatResolvesIsReportedUnderTheContainerItAttached() throws IOException {
		ReferenceAwareStepSpecRepository repository = repository("repo-map");
		repository.findAll();

		assertThat(repository.attached()).containsExactly("locate -> [survey-skills]");
		assertThat(repository.unresolved()).isEmpty();
	}

	@Test
	void aStepDeclaringNoReferenceIsNeitherRewrittenNorReported() throws IOException {
		ReferenceAwareStepSpecRepository repository = new ReferenceAwareStepSpecRepository(
				new YmlStepSpecRepository(steps(List.of()).toString(), List.of()),
				Map.of("locate", PackReferences.at(pack("repo-map"), "survey")));
		repository.findAll();

		assertThat(repository.attached()).isEmpty();
		assertThat(repository.unresolved()).isEmpty();
	}

	@Test
	void theRuntimeFolderIsOfferedToAStepDeclaringNothing() throws IOException {
		ReferenceAwareStepSpecRepository repository = runtimeRepository(List.of(), skillsFolder("counter"));
		repository.findAll();

		assertThat(repository.attached()).containsExactly("locate -> [runtime-skills]");
		assertThat(repository.unresolved()).isEmpty();
	}

	@Test
	void theRuntimeFolderJoinsTheContainersAStepDeclares() throws IOException {
		ReferenceAwareStepSpecRepository repository = runtimeRepository(List.of("repo-map"), skillsFolder("counter"));
		repository.findAll();

		assertThat(repository.attached()).containsExactly("locate -> [survey-skills, runtime-skills]");
	}

	@Test
	void theEmittedStepCarriesTheRuntimeFolderAmongItsResolvedReferences()
			throws IOException, ReflectiveOperationException {
		ReferenceAwareStepSpecRepository repository = runtimeRepository(List.of(), skillsFolder("counter"));
		StepSpec<?> step = repository.findAll().iterator().next();

		Action emitted = (Action) step.emit(context());
		Field resolved = emitted.getClass().getDeclaredField("resolvedReferences");
		resolved.setAccessible(true);

		@SuppressWarnings("unchecked")
		List<LlmReference> carried = (List<LlmReference>) resolved.get(emitted);
		assertThat(carried)
			.as("the attachment lines are written when the step is wrapped, before the emit"
					+ " path runs; if this goes red the deployed step stopped carrying what"
					+ " the report claims it carries, and the platform's private field is the"
					+ " only place that can still be seen")
			.extracting(LlmReference::getName)
			.containsExactly("runtime-skills");
	}

	@Test
	void aStepDeclaringASkillAndADocumentIsAttachedToBothHolders() throws IOException {
		ReferenceAwareStepSpecRepository repository = twoKindRepository(List.of("repo-map", "domain-guide"), true);
		repository.findAll();

		// One step, two kinds, one line: the container its skill folder belongs to, and
		// the document its references file declares.
		assertThat(repository.attached()).containsExactly("locate -> [survey-skills, domain-guide]");
		assertThat(repository.unresolved()).isEmpty();
	}

	@Test
	void theSameStepOnAPackWithoutTheReferencesFileAttachesTheSkillAndNamesTheOther() throws IOException {
		ReferenceAwareStepSpecRepository repository = twoKindRepository(List.of("repo-map", "domain-guide"), false);
		repository.findAll();

		// The pair to the test above, and the shape of the mistake it rules out: a run
		// that read only skill folders would present this pack's step exactly as it
		// presents the other one. Here the skill still attaches, so the line is not
		// vacuous, and the name that went missing is stated rather than left to the
		// upstream skip.
		assertThat(repository.attached()).containsExactly("locate -> [survey-skills]");
		assertThat(repository.unresolved()).containsExactly("step 'locate' declares reference 'domain-guide' that"
				+ " neither its definition's skills nor its references file carries");
	}

	@Test
	void aReferenceThePackAskedToBeUnfoldedIsReportedInTheFormItWasGiven() throws IOException {
		ReferenceAwareStepSpecRepository repository = formsRepository(formsPack(true));
		repository.findAll();

		// The pair to the test below, and the one that makes the other non-vacuous: a
		// line that always said "direct" would pass a pack that asked for nothing. The
		// names here are the ones the step declared, not the containers they resolved to
		// — the skill is asked about as `repo-map` even though it is attached as
		// `survey-skills`, because the shape is a property of the declaration.
		assertThat(repository.formsOffered()).containsExactly("locate forms [repo-map direct, notes-dir unfolding]");
	}

	@Test
	void aPackThatAskedForNothingReportsEveryReferenceItGaveAsDirect() throws IOException {
		ReferenceAwareStepSpecRepository repository = formsRepository(formsPack(false));
		repository.findAll();

		// Absent means direct, and the run says so for every name rather than naming only
		// the unusual case, which is what makes the line a statement about the whole
		// step. The attachment line is the shape the live tests pin, untouched by any of
		// this.
		assertThat(repository.formsOffered()).containsExactly("locate forms [repo-map direct, notes-dir direct]");
		assertThat(repository.attached()).containsExactly("locate -> [survey-skills, notes-dir]");
	}

	@Test
	void bothHoldersReachTheCallUnderTheirOwnPrefixesWithTheirOwnDescriptions() throws IOException {
		PackReferences refs = PackReferences.at(twoKindPack(true), "survey");
		StepSpecContext context = context();

		StepSpecContext carried = ReferenceAwareStepSpecRepository.carrying(context,
				List.of(refs.carried().get("repo-map"), refs.carried().get("domain-guide")));

		List<LlmReference> holders = carried.getAvailableReferences();
		assertThat(holders).extracting(LlmReference::getName).containsExactly("survey-skills", "domain-guide");
		// Each under its own prefix: the two prefixes differ, and every tool the skill
		// container lists sits behind the one that belongs to it.
		assertThat(holders.get(0).toolPrefix()).isNotEqualTo(holders.get(1).toolPrefix());
		assertThat(listed(holders.get(0))).isNotEmpty().allMatch((name) -> name.startsWith("survey_skills_"));
		// Both descriptions visible: each reference says what it is, in its own
		// contribution, and the two say different things.
		assertThat(holders.get(0).getDescription()).contains("Skills carried by");
		assertThat(holders.get(1).getDescription()).contains("Document domain.md");
		assertThat(holders.get(0).contribution()).contains("survey-skills").isNotEqualTo(holders.get(1).contribution());
	}

	private static List<String> listed(LlmReference reference) {
		return LlmReference.prefixedTools(reference).stream().map((tool) -> tool.getDefinition().getName()).toList();
	}

	private ReferenceAwareStepSpecRepository repository(String declared) throws IOException {
		return new ReferenceAwareStepSpecRepository(
				new YmlStepSpecRepository(steps(names(declared)).toString(), List.of()),
				Map.of("locate", PackReferences.at(pack("repo-map"), "survey")));
	}

	/**
	 * The wrapper over the same step declaring two names, standing for a definition that
	 * carries one of them as a skill and the other as a document.
	 * @param declared the names the step declares, in order
	 * @param referencesFile whether the pack writes {@code references.yml} at all — the
	 * variant without it is the pack that can only ever attach the skill
	 * @return the wrapper
	 */
	private ReferenceAwareStepSpecRepository twoKindRepository(List<String> declared, boolean referencesFile)
			throws IOException {
		return new ReferenceAwareStepSpecRepository(new YmlStepSpecRepository(steps(declared).toString(), List.of()),
				Map.of("locate", PackReferences.at(twoKindPack(referencesFile), "survey")));
	}

	private static List<String> names(String declared) {
		return (declared == null) ? List.of() : List.of(declared);
	}

	/**
	 * Write a staged step directory with the one step under test.
	 * @param declared the {@code references} entries to write; an empty list omits the
	 * key
	 * @return the directory a {@code YmlStepSpecRepository} reads
	 */
	private Path steps(List<String> declared) throws IOException {
		Path dir = Files.createDirectories(this.tmp.resolve("steps-" + String.join("+", declared)));
		StringBuilder step = new StringBuilder("""
				stepType: action
				name: locate
				description: "Locate the files the request is about"
				inputTypeNames:
				  - com.embabel.agent.domain.io.UserInput
				outputTypeName: RepoMap
				toolGroups:
				  - file
				""");
		if (!declared.isEmpty()) {
			step.append("references:\n");
			for (String name : declared) {
				step.append("  - ").append(name).append('\n');
			}
		}
		step.append("prompt: |\n  Find the files. {{userInput.content}}\n");
		Files.writeString(dir.resolve("0-locate.yml"), step.toString());
		return dir;
	}

	/**
	 * The pack of {@link #pack(String)}, additionally carrying the folder and the file a
	 * document reference resolves against.
	 * @param referencesFile whether to write {@code references.yml} declaring that file
	 * @return the pack directory
	 */
	private Path twoKindPack(boolean referencesFile) throws IOException {
		Path packDir = pack("repo-map");
		Files.createDirectories(packDir.resolve("docs"));
		Files.writeString(packDir.resolve("docs/domain.md"), "The domain of the survey pack.\n");
		if (referencesFile) {
			Files.writeString(packDir.resolve(PackReferences.REFERENCES_FILE), """
					references:
					  - name: domain-guide
					    kind: document
					    path: docs/domain.md
					""");
		}
		return packDir;
	}

	/**
	 * The pack of {@link #pack(String)}, additionally carrying a folder that a directory
	 * reference resolves against — the kind that lists tools, and so the kind a shape
	 * question can actually be asked about.
	 * @param asks whether {@code references.yml} adds {@code unfolding: true} to the
	 * entry
	 * @return the pack directory
	 */
	private Path formsPack(boolean asks) throws IOException {
		Path packDir = pack("repo-map");
		Files.createDirectories(packDir.resolve("notes"));
		Files.writeString(packDir.resolve("notes/one.md"), "One note.\n");
		Files.writeString(packDir.resolve(PackReferences.REFERENCES_FILE), """
				references:
				  - name: notes-dir
				    kind: directory
				    path: notes
				%s""".formatted(asks ? "    unfolding: true\n" : ""));
		return packDir;
	}

	/**
	 * The wrapper over one step declaring both kinds, over a pack that either asks for
	 * the folder to be unfolded or asks for nothing at all.
	 * @param packDir the pack whose references stand for the definition
	 * @return the wrapper
	 */
	private ReferenceAwareStepSpecRepository formsRepository(Path packDir) throws IOException {
		return new ReferenceAwareStepSpecRepository(
				new YmlStepSpecRepository(steps(List.of("repo-map", "notes-dir")).toString(), List.of()),
				Map.of("locate", PackReferences.at(packDir, "survey")));
	}

	/**
	 * A definition directory carrying one skill of the given name and nothing else.
	 * @param skillName the name the skill declares
	 * @return the pack directory
	 */
	private Path pack(String skillName) throws IOException {
		Path skill = this.tmp.resolve("survey/skills/" + skillName);
		Files.createDirectories(skill);
		Files.writeString(skill.resolve("SKILL.md"),
				"---\nname: " + skillName + "\ndescription: A skill for the test\n---\n\nRead these paths.\n");
		Files.createDirectories(this.tmp.resolve("survey/steps"));
		Files.writeString(this.tmp.resolve("survey/manifest.yml"), "name: survey\nversion: 0.1.0\n");
		return this.tmp.resolve("survey");
	}

	/**
	 * The wrapper over the step under test, given the runtime's own skills folder as the
	 * container every step is offered.
	 * @param declared the {@code references} entries the step writes; empty declares none
	 * @param skillsFolder the folder the runtime scans
	 * @return the wrapper
	 */
	private ReferenceAwareStepSpecRepository runtimeRepository(List<String> declared, Path skillsFolder)
			throws IOException {
		return new ReferenceAwareStepSpecRepository(new YmlStepSpecRepository(steps(declared).toString(), List.of()),
				declared.isEmpty() ? Map.of() : Map.of("locate", PackReferences.at(pack("repo-map"), "survey")),
				RuntimeSkills.at(skillsFolder.toString(), null).reference());
	}

	/**
	 * A folder carrying one skill folder per name, the shape the runtime's own scan
	 * reads.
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

	private static StepSpecContext context() {
		return new StepSpecContext("embabel-smith-spec-scope", DataDictionary.fromClasses("test", UserInput.class),
				List.of(), List.of(), List.of());
	}

	/**
	 * A delegate that counts the reads it was asked for, so a wrapper that quietly
	 * stopped delegating would fail rather than deploy nothing.
	 */
	private static final class RecordingDelegate implements StepSpecRepository {

		private final StepSpecRepository delegate;

		private int findAllCalls;

		RecordingDelegate(StepSpecRepository delegate) {
			this.delegate = delegate;
		}

		@Override
		public StepSpec<?> save(StepSpec<?> stepSpec) {
			return this.delegate.save(stepSpec);
		}

		@Override
		public Iterable<StepSpec<?>> findAll() {
			this.findAllCalls++;
			return this.delegate.findAll();
		}

	}

}
