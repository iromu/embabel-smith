/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.embabel.agent.core.Action;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentScope;
import com.embabel.agent.core.DataDictionary;
import org.iromu.embabel.smith.builder.eval.AgentSpecInvokerFactory;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.validation.AgentSpecValidator;
import org.iromu.embabel.smith.specformat.validation.ValidationResult;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// A green run is a claim about layout only: the validator never reads toolGroups and does not resolve condition names.
class BuilderAgentSpecSpecTest {

	// A spec's directory name is also its manifest name, which the first assertion below
	// checks.
	private static final List<String> SPEC_NAMES = List.of("builder-single-spec", "builder-process-composition",
			"builder-skill-from-process", "builder-spec-one-shot", "builder-agentic-blueprint", "builder-harness");

	private static Path specDir(String specName) {
		return BuilderAgentSpecPaths.directory(specName);
	}

	private static AgentSpec load(String specName) throws IOException {
		Path dir = specDir(specName);
		assertThat(dir.resolve("manifest.yml")).as("spec directory %s exists on disk", dir).isRegularFile();
		return new AgentSpecReader().read(dir);
	}

	/**
	 * Deploys a spec through the production factory and returns the actions the platform
	 * was handed, which is the compiled form of the spec's steps.
	 */
	private static List<Action> actionsDeployedBy(AgentSpec spec) {
		AgentPlatform platform = mock(AgentPlatform.class);
		when(platform.plus(any(DataDictionary.class))).thenAnswer((invocation) -> invocation.getArgument(0));
		List<Action> deployed = new ArrayList<>();
		when(platform.deploy(any(AgentScope.class))).thenAnswer((invocation) -> {
			deployed.addAll(invocation.getArgument(0, AgentScope.class).getActions());
			return platform;
		});
		new AgentSpecInvokerFactory(platform).invokerFor(spec);
		return deployed;
	}

	private static List<String> namesOf(List<Action> actions) {
		return actions.stream().map(Action::getName).sorted().toList();
	}

	// A spec that parses but is not the spec its directory claims to be is not the
	// capability anyone is pointing at.
	@Test
	void eachBuilderSpecLoadsFromItsDirectoryAsTheSpecItNames() throws IOException {
		for (String specName : SPEC_NAMES) {
			AgentSpec spec = load(specName);

			assertThat(spec.name()).as("manifest name of %s", specName).isEqualTo(specName);
			assertThat(spec.goal()).as("goal.yml of %s", specName).isNotNull();
			assertThat(spec.goal().isExported()).as("goal of %s is callable", specName).isTrue();
			assertThat(spec.steps()).as("steps/ of %s", specName).isNotEmpty();
		}
	}

	// The structural form of the specs' no-BackgroundMessage rule: that type is on the
	// validator's framework
	// list, so validation passes whether or not a step names it — and its polymorphic
	// parts cost POC 27 its run.
	@Test
	void everyBuilderSpecDeclaresItsOwnTypeForEveryStepAndGoalOutput() throws IOException {
		for (String specName : SPEC_NAMES) {
			AgentSpec spec = load(specName);

			for (ActionStepSpec step : spec.steps()) {
				assertThat(spec.type(step.outputTypeName()))
					.as("output type '%s' of step %s in %s is declared under types/", step.outputTypeName(),
							step.name(), specName)
					.isNotNull();
			}
			assertThat(spec.type(spec.goalOutputType()))
				.as("goal output type '%s' of %s is declared under types/", spec.goalOutputType(), specName)
				.isNotNull();
		}
	}

	// Says nothing about toolGroups or condition names, which the validator never reads —
	// see the class note.
	@Test
	void eachBuilderSpecPassesTheAgentSpecValidator() throws IOException {
		for (String specName : SPEC_NAMES) {
			ValidationResult result = new AgentSpecValidator().validate(load(specName));

			assertThat(result.isValid()).as("validation issues on %s: %s", specName, result.issues()).isTrue();
		}
	}

	// A dropped, renamed or refused step leaves this list unequal to the spec's steps; a
	// spec Embabel cannot
	// express throws before returning.
	@Test
	void eachBuilderSpecDeploysEveryStepThroughTheProductionInvokerFactory() throws IOException {
		for (String specName : SPEC_NAMES) {
			AgentSpec spec = load(specName);

			List<Action> actions = actionsDeployedBy(spec);
			List<String> stepNames = spec.steps().stream().map(ActionStepSpec::name).sorted().toList();

			assertThat(actions).as("%s deployed one action per step", specName).hasSize(spec.steps().size());
			assertThat(namesOf(actions)).as("deployed action names of %s", specName).isEqualTo(stepNames);
		}
	}

	// The name says "three" because META-INF/native-image/.../reachability-metadata.json
	// lists this method name verbatim.
	@Test
	void theThreeBuilderSpecsExportDistinctGoalNames() throws IOException {
		List<String> goals = new ArrayList<>();
		for (String specName : SPEC_NAMES) {
			goals.add(load(specName).goal().name());
		}

		assertThat(goals).as("exported goal names, in %s order", SPEC_NAMES)
			.hasSize(SPEC_NAMES.size())
			.doesNotHaveDuplicates();
	}

	// The envelope is read from the spec, not hardcoded: renaming the property without
	// renaming it in the prompt must fail here.
	@Test
	void theStepThatProducesTheGoalOutputNamesTheEnvelopeItsGoalTypeDeclares() throws IOException {
		for (String specName : List.of("builder-spec-one-shot", "builder-agentic-blueprint", "builder-harness")) {
			AgentSpec spec = load(specName);
			DynamicTypeDef goalType = spec.type(spec.goalOutputType());

			assertThat(goalType.ownProperties())
				.as("goal output type %s of %s is a one-key envelope", spec.goalOutputType(), specName)
				.hasSize(1);
			String envelope = goalType.ownProperties().get(0).name();
			List<String> producers = spec.steps()
				.stream()
				.filter((step) -> spec.goalOutputType().equals(step.outputTypeName()))
				.map(ActionStepSpec::name)
				.toList();

			assertThat(producers).as("steps of %s producing its goal output", specName).isNotEmpty();
			for (String stepName : producers) {
				assertThat(spec.step(stepName).prompt())
					.as("step %s of %s shows the reply as an object keyed by the property its own output type declares",
							stepName, specName)
					.contains("\"" + envelope + "\"");
			}
		}
	}

}
