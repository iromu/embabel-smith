/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.embabel.agent.api.reference.LlmReference;
import com.embabel.agent.skills.Skills;
import com.embabel.agent.skills.script.NoOpExecutionEngine;
import com.embabel.agent.skills.script.ProcessSkillScriptExecutionEngine;
import com.embabel.agent.skills.script.ScriptTool;
import com.embabel.agent.skills.support.LoadedSkill;
import com.embabel.agent.spec.yml.YmlStepSpecRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * One pack, two steps, one script-bearing skill folder: the step that reads the skill's
 * instructions is offered no script tool, the step whose job is to run its scripts is,
 * and the run report says which is which.
 *
 * <p>
 * <b>Why this is the step path and not the references layer again.</b>
 * {@link PackReferencesTest#oneFolderDeclaredTwiceHandsItsScriptsToTheEntryThatAskedAndNotToTheOther}
 * already shows a {@code references.yml} can mark one of two entries pointing at the same
 * folder. That is only half the claim: a marked entry is a container, and what a model is
 * offered is decided when a step's declaration becomes the reference attached to that
 * step. So everything here is asked of the step — which container {@code attached()} says
 * each step was given, what that container hands out, and what {@code scriptsOffered()}
 * says about each step in the report's own words.
 *
 * <p>
 * <b>The mechanism, since the one the box names does not exist.</b>
 * {@code SkillFilter.WITHOUT_SCRIPTS} is inert in the platform version this repo builds
 * against: {@code Skills.tools()} iterates every loaded skill calling
 * {@code getScriptTools} on the engine the container holds — it never calls
 * {@code SkillFilter.accept}, and the filter field is read only by the data class's own
 * {@code copy}, {@code equals}, {@code hashCode} and {@code toString}. So removing a
 * filter would mutate nothing, and the split is carried by the engine instead:
 * {@code PackReferences.construct} hands the run's engine to a {@code skills} entry that
 * wrote {@code scripts: true} and no engine to one that did not, which is a per-entry
 * decision, made once, that this test confirms reaches the step.
 *
 * <p>
 * <b>The cost the mechanism accepts.</b> Two entries means two containers, and Embabel
 * prefixes a callable name with the reference name, so one skill folder is reachable
 * under two prefixes here. The skills themselves are identical on both sides, which is
 * what the comparison below is for: the difference between the two steps' surfaces is the
 * script tool and nothing else.
 *
 * <p>
 * <b>The control, because the reading step's silence is the easy half.</b> A step offered
 * no script tool is also what a switched-off run says about every step, so the second
 * case switches the engine off and says so: there the two steps agree, which is what
 * makes the first case's disagreement a split rather than the switch.
 *
 * <p>
 * Runs with no model and no endpoint, and executes no script — the question is what is
 * offered.
 *
 * @author Ivan Rodriguez
 */
class ScriptSplitAcrossStepsTest {

	@TempDir
	Path tmp;

	@Test
	void onePackTwoStepsGiveTheReadingStepNoScriptToolAndTheExecutingStepOne() throws IOException {
		Path packDir = packWithScript();
		PackReferences refs = PackReferences.at(packDir, "survey", Set.of(),
				ProcessSkillScriptExecutionEngine.confinedTo(packDir.toString()));
		ReferenceAwareStepSpecRepository steps = repository(refs);

		steps.findAll();

		// Neither step's answer may be an unanswered question: an unresolved name offers
		// no script tool for the wrong reason, and upstream's own handling of a miss is a
		// silent skip.
		assertThat(steps.unresolved()).as("both declarations resolved").isEmpty();
		// The order is the delegate repository's, which returns the steps by name rather
		// than by the prefix of their file, so only the content is this class's to pin.
		assertThat(steps.attached()).as("each step was attached to the entry it named, and the two differ")
			.containsExactlyInAnyOrder("read -> [atlas-read]", "execute -> [atlas-run]");

		LlmReference reading = refs.carried().get("atlas-read");
		LlmReference executing = refs.carried().get("atlas-run");
		assertThat(scriptTools(executing)).as("the entry that asked for scripts hands its script out as a call")
			.isNotEmpty();
		assertThat(scriptTools(reading)).as("the entry that did not is the reading shape, engine on or not").isEmpty();
		assertThat(plainTools(executing)).as("and the two surfaces differ by that script and nothing else")
			.isEqualTo(plainTools(reading));
		assertThat(skillNames(executing)).as("the same skills on both sides, not a thinner pack")
			.isEqualTo(skillNames(reading));
		// The one thing the split does cost: two containers, so two wire prefixes for one
		// folder. Stated rather than left for a reader comparing tool names to discover.
		assertThat(executing.getName()).as("two entries, so one folder is reachable under two prefixes")
			.isNotEqualTo(reading.getName());

		assertThat(steps.scriptsOffered()).as("the report distinguishes the two steps in its own words")
			.containsExactlyInAnyOrder("read offers no script tool", "execute can call a script via [atlas-run]");
	}

	@Test
	void withTheEngineSwitchedOffTheTwoStepsAgreeWhichIsWhatMakesTheOtherCaseASplit() throws IOException {
		Path packDir = packWithScript();
		PackReferences refs = PackReferences.at(packDir, "survey", Set.of(), NoOpExecutionEngine.INSTANCE);
		ReferenceAwareStepSpecRepository steps = repository(refs);

		steps.findAll();

		// The same pack, the same declarations, the same marking, the same two steps — so
		// the only thing that changed is the engine, and the only thing that changed in
		// the report is that the split is gone. The reading step's line is unchanged from
		// the case above, which is the leg that keeps that line from being an artifact of
		// how it was built.
		assertThat(steps.unresolved()).isEmpty();
		assertThat(steps.attached()).as("the attachments are the marking's, not the engine's")
			.containsExactlyInAnyOrder("read -> [atlas-read]", "execute -> [atlas-run]");
		assertThat(steps.scriptsOffered()).as("with nothing able to run a script, neither step is offered one")
			.containsExactlyInAnyOrder("read offers no script tool", "execute offers no script tool");
	}

	/**
	 * The two staged steps, both answered by the one definition's references.
	 * @param refs the references the pack's definition answers with
	 * @return the repository the scope builder would be handed
	 */
	private ReferenceAwareStepSpecRepository repository(PackReferences refs) {
		return new ReferenceAwareStepSpecRepository(new YmlStepSpecRepository(steps().toString(), List.of()),
				Map.of("read", refs, "execute", refs));
	}

	/**
	 * A pack whose {@code references.yml} declares one skills folder twice, the second
	 * entry asking for scripts and the first not. The folder is outside the two
	 * {@link PackSkills} reads on its own, so the declared entries are the only way
	 * either step reaches it.
	 * @return the pack directory
	 * @throws IOException if the fixture cannot be written
	 */
	private Path packWithScript() throws IOException {
		Path packDir = Files.createDirectories(this.tmp.resolve("survey"));
		Path skill = Files.createDirectories(packDir.resolve("extra/atlas"));
		Files.writeString(skill.resolve("SKILL.md"), "---\nname: atlas\ndescription: A skill for the test\n---\n\n"
				+ "Read these paths, or run the map over them.\n");
		Path scripts = Files.createDirectories(skill.resolve("scripts"));
		Files.writeString(scripts.resolve("map.sh"), "#!/bin/bash\necho mapped\n");
		scripts.resolve("map.sh").toFile().setExecutable(true);
		Files.writeString(packDir.resolve(PackReferences.REFERENCES_FILE), """
				references:
				  - name: atlas-read
				    kind: skills
				    path: extra
				  - name: atlas-run
				    kind: skills
				    path: extra
				    scripts: true
				""");
		Files.createDirectories(packDir.resolve("steps"));
		Files.writeString(packDir.resolve("manifest.yml"), "name: survey\nversion: 0.1.0\n");
		return packDir;
	}

	/**
	 * Two steps of one pack: one whose job is to read the skill's instructions, one whose
	 * job is to run its scripts. They differ only in the entry each names.
	 * @return the directory a {@code YmlStepSpecRepository} reads
	 */
	private Path steps() {
		try {
			Path dir = Files.createDirectories(this.tmp.resolve("survey/steps"));
			Files.writeString(dir.resolve("0-read.yml"), """
					stepType: action
					name: read
					description: "Read the instructions the skill carries"
					inputTypeNames:
					  - com.embabel.agent.domain.io.UserInput
					outputTypeName: RepoMap
					toolGroups:
					  - file
					references:
					  - atlas-read
					prompt: |
					  Say what the files are. {{userInput.content}}
					""");
			Files.writeString(dir.resolve("1-execute.yml"), """
					stepType: action
					name: execute
					description: "Run the skill's script over the files"
					inputTypeNames:
					  - RepoMap
					outputTypeName: Findings
					toolGroups:
					  - file
					references:
					  - atlas-run
					prompt: |
					  Run it.
					""");
			return dir;
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * The scripts a reference actually hands out as callable, asked of the reference
	 * rather than inferred from the engine, as {@code callableScripts} in the repository
	 * under test asks it.
	 * @param reference the value to ask
	 * @return the callable scripts, by name
	 */
	private static List<String> scriptTools(LlmReference reference) {
		return reference.tools()
			.stream()
			.filter(ScriptTool.class::isInstance)
			.map((tool) -> tool.getDefinition().getName())
			.toList();
	}

	/**
	 * Everything a reference hands out that is not a script.
	 * @param reference the value to ask
	 * @return the other callables, by name
	 */
	private static List<String> plainTools(LlmReference reference) {
		return reference.tools()
			.stream()
			.filter((tool) -> !(tool instanceof ScriptTool))
			.map((tool) -> tool.getDefinition().getName())
			.toList();
	}

	/**
	 * The skills a container loaded, which is the same on both surfaces or the split was
	 * made by shrinking the pack rather than by taking a tool off it.
	 * @param reference the container
	 * @return the loaded skill names
	 */
	private static List<String> skillNames(LlmReference reference) {
		return ((Skills) reference).getSkills().stream().map(LoadedSkill::getName).toList();
	}

}
