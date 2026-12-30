/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.validation;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.PropertyDef;
import org.iromu.embabel.smith.specformat.model.SubagentSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSpecSubagentTest {

	private static final Set<String> DEPLOYED = Set.of("star-news-finder");

	@Test
	void refusesADanglingSubagentNameNamingTheStep(@TempDir Path dir) throws Exception {
		write(spec(step(List.of(new SubagentSpec("ghost", null)), null)), dir);

		ValidationResult result = validatorWithDeployed().validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("DANGLING_SUBAGENT");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("ghost").contains("actOnIt").contains("[star-news-finder]");
		assertThat(issues.get(0).location()).isEqualTo("steps/actOnIt.yml");
	}

	@Test
	void acceptsASubagentNameTheDeployAnswers(@TempDir Path dir) throws Exception {
		write(spec(step(List.of(new SubagentSpec("star-news-finder", "UserInput")), null)), dir);

		ValidationResult result = validatorWithDeployed().validate(dir);

		assertThat(result.isValid()).isTrue();
		assertThat(result.issues()).isEmpty();
	}

	@Test
	void refusesASubagentWithNoName(@TempDir Path dir) throws Exception {
		write(spec(step(List.of(new SubagentSpec(null, null)), null)), dir);

		ValidationResult result = validatorWithDeployed().validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("SUBAGENT_UNNAMED");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("actOnIt");
	}

	@Test
	void refusesASubagentConsumingTypeNothingDeclares(@TempDir Path dir) throws Exception {
		write(spec(step(List.of(new SubagentSpec("star-news-finder", "GhostType")), null)), dir);

		ValidationResult result = validatorWithDeployed().validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("DANGLING_TYPE_REF");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("GhostType").contains("star-news-finder");
	}

	@Test
	void acceptsASubagentConsumingTypeTheSpecDeclares(@TempDir Path dir) throws Exception {
		DynamicTypeDef starPerson = new DynamicTypeDef("StarPerson", "the person and their sign",
				List.of(new PropertyDef("name", "string", "who"), new PropertyDef("sign", "string", "their sign")),
				List.of(), true);
		AgentSpec spec = spec(step(List.of(new SubagentSpec("star-news-finder", "StarPerson")), null));
		write(new AgentSpec(spec.manifest(), spec.goal(), spec.steps(), List.of(starPerson)), dir);

		ValidationResult result = validatorWithDeployed().validate(dir);

		assertThat(result.isValid()).isTrue();
		assertThat(result.issues()).isEmpty();
	}

	@Test
	void refusesADanglingToolsNameNamingTheStep(@TempDir Path dir) throws Exception {
		write(spec(step(null, List.of("search_web"))), dir);

		ValidationResult result = validatorWithDeployed().validate(dir);

		assertThat(result.isValid()).isFalse();
		List<ValidationIssue> issues = result.issuesWithCode("DANGLING_TOOL");
		assertThat(issues).hasSize(1);
		assertThat(issues.get(0).message()).contains("search_web").contains("actOnIt");
		assertThat(issues.get(0).location()).isEqualTo("steps/actOnIt.yml");
	}

	@Test
	void acceptsAToolsNameTheDeployAnswers(@TempDir Path dir) throws Exception {
		write(spec(step(null, List.of("star-news-finder"))), dir);

		ValidationResult result = validatorWithDeployed().validate(dir);

		assertThat(result.isValid()).isTrue();
		assertThat(result.issues()).isEmpty();
	}

	@Test
	void keepsTheDanglingChecksSilentWhereNoVocabularyWasGiven(@TempDir Path dir) throws Exception {
		write(spec(step(List.of(new SubagentSpec("ghost", null)), List.of("search_web"))), dir);

		ValidationResult result = new AgentSpecValidator().validate(dir);

		assertThat(result.issuesWithCode("DANGLING_SUBAGENT")).isEmpty();
		assertThat(result.issuesWithCode("DANGLING_TOOL")).isEmpty();
	}

	@Test
	void stillChecksTheDeclarationShapeWithoutAVocabulary(@TempDir Path dir) throws Exception {
		write(spec(step(List.of(new SubagentSpec(" ", "StarPerson")), null)), dir);

		ValidationResult result = new AgentSpecValidator().validate(dir);

		assertThat(result.isValid()).isFalse();
		assertThat(result.issuesWithCode("SUBAGENT_UNNAMED")).hasSize(1);
	}

	// --- fixtures ------------------------------------------------------------

	private static AgentSpecValidator validatorWithDeployed() {
		return new AgentSpecValidator(AgentSpecValidator.defaultFrameworkTypes(), DEPLOYED);
	}

	private static void write(AgentSpec spec, Path dir) throws IOException {
		new AgentSpecWriter().write(spec, dir);
	}

	private static ActionStepSpec step(List<SubagentSpec> subagents, List<String> tools) {
		return new ActionStepSpec(ActionStepSpec.STEP_TYPE, "actOnIt", "Do the thing",
				List.of(SampleAgentSpecs.USER_INPUT), SampleAgentSpecs.BACKGROUND_MESSAGE,
				"Work on: {{userInput.content}}", null, null, null, null, null, null, null, null, null, tools,
				subagents, null);
	}

	private static AgentSpec spec(ActionStepSpec step) {
		GoalStepSpec goal = new GoalStepSpec("goal", "workDone", "The work is done",
				SampleAgentSpecs.BACKGROUND_MESSAGE, true);
		return new AgentSpec(new AgentSpecManifest("subagents", "1.0.0"), goal, null, List.of(step), List.of(),
				List.of(), null);
	}

}
