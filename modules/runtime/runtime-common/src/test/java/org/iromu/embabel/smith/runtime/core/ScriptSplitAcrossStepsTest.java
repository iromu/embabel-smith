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
import com.embabel.agent.skills.Skills;
import com.embabel.agent.skills.script.NoOpExecutionEngine;
import com.embabel.agent.skills.script.ProcessSkillScriptExecutionEngine;
import com.embabel.agent.skills.script.ScriptTool;
import com.embabel.agent.skills.support.LoadedSkill;
import com.embabel.agent.spec.yml.YmlStepSpecRepository;
import org.iromu.embabel.smith.specformat.model.ReferenceSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class ScriptSplitAcrossStepsTest {

	@TempDir
	Path tmp;

	@Test
	void oneSpecTwoStepsGiveTheReadingStepNoScriptToolAndTheExecutingStepOne() throws IOException {
		Path specDir = specWithScript();
		AgentSpecReferences refs = AgentSpecReferences.at(specDir, "survey", declarations(), Set.of(),
				ProcessSkillScriptExecutionEngine.confinedTo(specDir.toString()));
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
		assertThat(skillNames(executing)).as("the same skills on both sides, not a thinner spec")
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
		Path specDir = specWithScript();
		AgentSpecReferences refs = AgentSpecReferences.at(specDir, "survey", declarations(), Set.of(),
				NoOpExecutionEngine.INSTANCE);
		ReferenceAwareStepSpecRepository steps = repository(refs);

		steps.findAll();

		// The same spec, the same declarations, the same marking, the same two steps — so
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
	 * @param refs the references the spec's definition answers with
	 * @return the repository the scope builder would be handed
	 */
	private ReferenceAwareStepSpecRepository repository(AgentSpecReferences refs) {
		return new ReferenceAwareStepSpecRepository(new YmlStepSpecRepository(steps().toString(), List.of()),
				Map.of("read", refs, "execute", refs));
	}

	private Path specWithScript() throws IOException {
		Path specDir = Files.createDirectories(this.tmp.resolve("survey"));
		Path skill = Files.createDirectories(specDir.resolve("extra/atlas"));
		Files.writeString(skill.resolve("SKILL.md"), "---\nname: atlas\ndescription: A skill for the test\n---\n\n"
				+ "Read these paths, or run the map over them.\n");
		Path scripts = Files.createDirectories(skill.resolve("scripts"));
		Files.writeString(scripts.resolve("map.sh"), "#!/bin/bash\necho mapped\n");
		scripts.resolve("map.sh").toFile().setExecutable(true);
		Files.createDirectories(specDir.resolve("steps"));
		Files.writeString(specDir.resolve("manifest.yml"), "name: survey\nversion: 0.1.0\n");
		return specDir;
	}

	/**
	 * The two declarations the spec's steps name: one folder read as instructions, the
	 * same folder a second time with the scripts switch on.
	 * @return the declarations the steps' references answer against
	 */
	private static List<ReferenceSpec> declarations() {
		return List.of(new ReferenceSpec("atlas-read", "skills", "extra", null, null),
				new ReferenceSpec("atlas-run", "skills", "extra", true, null));
	}

	/**
	 * Two steps of one spec: one whose job is to read the skill's instructions, one whose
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

	private static List<String> skillNames(LlmReference reference) {
		return ((Skills) reference).getSkills().stream().map(LoadedSkill::getName).toList();
	}

}
