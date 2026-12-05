/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.builder.core;

import com.embabel.agent.core.Action;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentScope;
import com.embabel.agent.core.DataDictionary;
import com.embabel.smith.builder.eval.AgentSpecInvokerFactory;
import com.embabel.smith.common.io.AgentSpecReader;
import com.embabel.smith.common.model.ActionStepSpec;
import com.embabel.smith.common.model.AgentSpec;
import com.embabel.smith.common.model.DynamicTypeDef;
import com.embabel.smith.common.validation.AgentSpecValidator;
import com.embabel.smith.common.validation.ValidationResult;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The builder packs under {@code specs/} are loadable, valid and deployable, so they are
 * capabilities rather than a directory nobody reads.
 *
 * <p>
 * Deploying is the assertion that matters: the builder's flow is reachable today only
 * through Java, so a pack that merely parses would be an artifact no code loads. Read,
 * validate, then assemble and deploy — that last step is what proves the pack is
 * expressed in terms {@code StepSpecAgentScopeBuilder} can consume, and where a pack
 * written for a format this repo does not implement would fail.
 *
 * <p>
 * A green run is a claim about layout, references and prompts reaching the model, nothing
 * more. {@link AgentSpecValidator} does not read {@code toolGroups} and does not resolve
 * {@code pre} or {@code post} condition names — a name resolving to nothing is
 * indistinguishable from one resolving correctly, the same defect class as
 * {@code eval/ToolGroupBindingTest}'s misspelled group.
 *
 * <p>
 * Packs are classpath resources addressed through {@link BuilderPackPaths}, never against
 * the working directory, so the run does not depend on where it was launched from. The
 * platform double is {@code eval/ToolGroupBindingTest}'s unchanged; everything under
 * examination — writer, assembler, type mapper, {@code PromptedActionSpec.emit} — runs
 * unmocked, and the returned invoker is never called because that would be a model call
 * and this test is about the artifact, not the answers.
 *
 * <p>
 * {@link #load(String)} asserts the manifest is a regular file and names the path it
 * tried, so a pack directory that goes missing fails every test here rather than passing
 * quietly on the packs that remain.
 *
 * @author Ivan Rodriguez
 */
class BuilderAgentSpecPackTest {

	// A pack's directory name is also its manifest name, which the first assertion below
	// checks.
	private static final List<String> PACK_NAMES = List.of("builder-single-spec", "builder-process-composition",
			"builder-skill-from-process", "builder-spec-one-shot", "builder-agentic-blueprint", "builder-harness");

	private static Path packDir(String packName) {
		return BuilderPackPaths.directory(packName);
	}

	private static AgentSpec load(String packName) throws IOException {
		Path dir = packDir(packName);
		assertThat(dir.resolve("manifest.yml")).as("pack directory %s exists on disk", dir).isRegularFile();
		return new AgentSpecReader().read(dir);
	}

	/**
	 * Deploys a pack through the production factory and returns the actions the platform
	 * was handed, which is the compiled form of the pack's steps.
	 */
	private static List<Action> actionsDeployedBy(AgentSpec pack) {
		AgentPlatform platform = mock(AgentPlatform.class);
		when(platform.plus(any(DataDictionary.class))).thenAnswer((invocation) -> invocation.getArgument(0));
		List<Action> deployed = new ArrayList<>();
		when(platform.deploy(any(AgentScope.class))).thenAnswer((invocation) -> {
			deployed.addAll(invocation.getArgument(0, AgentScope.class).getActions());
			return platform;
		});
		new AgentSpecInvokerFactory(platform).invokerFor(pack);
		return deployed;
	}

	private static List<String> namesOf(List<Action> actions) {
		return actions.stream().map(Action::getName).sorted().toList();
	}

	// A pack that parses but is not the pack its directory claims to be is not the
	// capability anyone is pointing at.
	@Test
	void eachBuilderPackLoadsFromItsDirectoryAsThePackItNames() throws IOException {
		for (String packName : PACK_NAMES) {
			AgentSpec pack = load(packName);

			assertThat(pack.name()).as("manifest name of %s", packName).isEqualTo(packName);
			assertThat(pack.goal()).as("goal.yml of %s", packName).isNotNull();
			assertThat(pack.goal().isExported()).as("goal of %s is callable", packName).isTrue();
			assertThat(pack.steps()).as("steps/ of %s", packName).isNotEmpty();
		}
	}

	// The structural form of the packs' no-BackgroundMessage rule: that type is on the
	// validator's framework
	// list, so validation passes whether or not a step names it — and its polymorphic
	// parts cost POC 27 its run.
	@Test
	void everyBuilderPackDeclaresItsOwnTypeForEveryStepAndGoalOutput() throws IOException {
		for (String packName : PACK_NAMES) {
			AgentSpec pack = load(packName);

			for (ActionStepSpec step : pack.steps()) {
				assertThat(pack.type(step.outputTypeName()))
					.as("output type '%s' of step %s in %s is declared under types/", step.outputTypeName(),
							step.name(), packName)
					.isNotNull();
			}
			assertThat(pack.type(pack.goalOutputType()))
				.as("goal output type '%s' of %s is declared under types/", pack.goalOutputType(), packName)
				.isNotNull();
		}
	}

	// Says nothing about toolGroups or condition names, which the validator never reads —
	// see the class note.
	@Test
	void eachBuilderPackPassesTheAgentSpecValidator() throws IOException {
		for (String packName : PACK_NAMES) {
			ValidationResult result = new AgentSpecValidator().validate(load(packName));

			assertThat(result.isValid()).as("validation issues on %s: %s", packName, result.issues()).isTrue();
		}
	}

	// A dropped, renamed or refused step leaves this list unequal to the pack's steps; a
	// pack Embabel cannot
	// express throws before returning.
	@Test
	void eachBuilderPackDeploysEveryStepThroughTheProductionInvokerFactory() throws IOException {
		for (String packName : PACK_NAMES) {
			AgentSpec pack = load(packName);

			List<Action> actions = actionsDeployedBy(pack);
			List<String> stepNames = pack.steps().stream().map(ActionStepSpec::name).sorted().toList();

			assertThat(actions).as("%s deployed one action per step", packName).hasSize(pack.steps().size());
			assertThat(namesOf(actions)).as("deployed action names of %s", packName).isEqualTo(stepNames);
		}
	}

	// Distinct because a shared goal name would let one pack answer for another, and the
	// exported goals
	// are what an A2A card advertises separately. Pre-check only: two packs share the
	// type name
	// ProcessScope with different properties, so a single scope is not free and these
	// deploy one at a
	// time. The name still says "three" because
	// META-INF/native-image/.../reachability-metadata.json lists it verbatim.
	@Test
	void theThreeBuilderPacksExportDistinctGoalNames() throws IOException {
		List<String> goals = new ArrayList<>();
		for (String packName : PACK_NAMES) {
			goals.add(load(packName).goal().name());
		}

		assertThat(goals).as("exported goal names, in %s order", PACK_NAMES)
			.hasSize(PACK_NAMES.size())
			.doesNotHaveDuplicates();
	}

	// The platform only tells the model about the output type and parses the reply with
	// no validation against
	// it, so a step prompt describing a different object is a second, competing shape
	// instruction. Read from
	// the pack rather than hardcoded, so renaming the property without renaming it in the
	// prompt fails here.
	// The three planning packs are excluded: their goals carry artifacts Java consumes
	// field by field.
	@Test
	void theStepThatProducesTheGoalOutputNamesTheEnvelopeItsGoalTypeDeclares() throws IOException {
		for (String packName : List.of("builder-spec-one-shot", "builder-agentic-blueprint", "builder-harness")) {
			AgentSpec pack = load(packName);
			DynamicTypeDef goalType = pack.type(pack.goalOutputType());

			assertThat(goalType.ownProperties())
				.as("goal output type %s of %s is a one-key envelope", pack.goalOutputType(), packName)
				.hasSize(1);
			String envelope = goalType.ownProperties().get(0).name();
			List<String> producers = pack.steps()
				.stream()
				.filter((step) -> pack.goalOutputType().equals(step.outputTypeName()))
				.map(ActionStepSpec::name)
				.toList();

			assertThat(producers).as("steps of %s producing its goal output", packName).isNotEmpty();
			for (String stepName : producers) {
				assertThat(pack.step(stepName).prompt())
					.as("step %s of %s shows the reply as an object keyed by the property its own output type declares",
							stepName, packName)
					.contains("\"" + envelope + "\"");
			}
		}
	}

}
