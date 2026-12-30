/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.embabel.agent.core.Action;
import com.embabel.agent.core.Agent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentScope;
import com.embabel.agent.core.DataDictionary;
import com.embabel.agent.core.Goal;
import org.iromu.embabel.smith.builder.core.BuilderAgentSpecPaths;
import org.iromu.embabel.smith.builder.improve.Refiner;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CollaborationStructureIsFixedByConstructionTest {

	private static final List<String> SPEC_NAMES = List.of("builder-single-spec", "builder-process-composition",
			"builder-skill-from-process");

	/**
	 * Marks a prompt the rewriter touched, so "the prompts did change" is checkable. The
	 * lambda answers the two-argument half of {@link PromptRewriter}; {@code Refiner}
	 * calls the three-argument overload, whose default delegates here.
	 */
	private static final String REWRITTEN = "[rewritten] ";

	private static Path specDir(String specName) {
		return BuilderAgentSpecPaths.directory(specName);
	}

	private static AgentSpec load(String specName) throws IOException {
		Path dir = specDir(specName);
		assertThat(dir.resolve("manifest.yml")).as("spec directory %s exists on disk", dir).isRegularFile();
		return new AgentSpecReader().read(dir);
	}

	private static MultiAgentSpec builderProcess() throws IOException {
		List<AgentSpec> specs = new ArrayList<>();
		for (String specName : SPEC_NAMES) {
			specs.add(load(specName));
		}
		return new MultiAgentSpec("builder-improvement", specs);
	}

	/**
	 * The candidate the loop would produce. {@code improve/} refines one spec at a time
	 * and no shipped code rebuilds a process from refined specs, so this reconstruction —
	 * same specs, same order, parent's manifest — is the minimal faithful one.
	 */
	private static MultiAgentSpec mutated(MultiAgentSpec parent) {
		Refiner refiner = new Refiner((prompt, feedback) -> REWRITTEN + prompt);
		List<AgentSpec> candidates = new ArrayList<>();
		for (AgentSpec spec : parent.agents()) {
			candidates.add(refiner.refine(spec, failedTraces(spec), "test-model").candidate());
		}
		return new MultiAgentSpec(parent.manifest(), candidates);
	}

	/**
	 * Every step marked {@code failed}, which is what asks the rewriter about all of
	 * them.
	 */
	private static List<TraceRecord> failedTraces(AgentSpec spec) {
		List<TraceRecord.StepRecord> steps = spec.steps()
			.stream()
			.map((step) -> new TraceRecord.StepRecord(step.name(), "failed", 12L, "not JSON"))
			.toList();
		return List.of(new TraceRecord("run-1", Instant.now(), null, null, spec.goal().name(),
				"Describe the process of drafting an agent spec", "clef", "standard", steps, false,
				"the goal output was not parseable JSON", null));
	}

	/**
	 * Deploys through the production {@link AgentSpecInvokerFactory} against a mock
	 * platform and reports what the platform was handed. The returned invoker is never
	 * called — that would be a model call.
	 */
	private static Deployment deploy(MultiAgentSpec multiAgentSpec) {
		AgentPlatform platform = mock(AgentPlatform.class);
		// A double contributing no types returns its argument: the dictionary the real
		// path compiles with.
		when(platform.plus(any(DataDictionary.class))).thenAnswer((invocation) -> invocation.getArgument(0));
		List<AgentScope> scopes = new ArrayList<>();
		when(platform.deploy(any(AgentScope.class))).thenAnswer((invocation) -> {
			scopes.add(invocation.getArgument(0, AgentScope.class));
			return platform;
		});
		List<Agent> agents = new ArrayList<>();
		when(platform.deploy(any(Agent.class))).thenAnswer((invocation) -> {
			agents.add(invocation.getArgument(0, Agent.class));
			return platform;
		});
		new AgentSpecInvokerFactory(platform).invokerFor(multiAgentSpec);
		return new Deployment(scopes, agents);
	}

	/**
	 * What a deploy put on the platform, in call order.
	 */
	private record Deployment(List<AgentScope> scopes, List<Agent> agents) {

		private List<String> actionNames() {
			assertThat(this.scopes).as("one scope was deployed").hasSize(1);
			return this.scopes.get(0).getActions().stream().map(Action::getName).toList();
		}

		private List<String> scopeGoalNames() {
			assertThat(this.scopes).as("one scope was deployed").hasSize(1);
			return this.scopes.get(0).getGoals().stream().map(Goal::getName).toList();
		}

		private List<String> entryGoalNames() {
			assertThat(this.agents).as("one narrowed agent was deployed").hasSize(1);
			return this.agents.get(0).getGoals().stream().map(Goal::getName).toList();
		}

		private String entryGoal() {
			List<String> goals = entryGoalNames();
			assertThat(goals).as("the deployed agent is narrowed to the single goal the run delivers").hasSize(1);
			return goals.get(0);
		}
	}

	private static List<String> agentNamesOf(MultiAgentSpec multiAgentSpec) {
		return multiAgentSpec.agents().stream().map(AgentSpec::name).toList();
	}

	private static Map<String, String> promptsOf(AgentSpec spec) {
		Map<String, String> prompts = new LinkedHashMap<>();
		for (ActionStepSpec step : spec.steps()) {
			prompts.put(step.name(), step.prompt());
		}
		return prompts;
	}

	/**
	 * Each step's planner conditions as {@code [pre, post]}. {@code ActionStepSpec}'s
	 * canonical constructor normalizes a null to an empty list, so these are never null.
	 */
	private static Map<String, List<List<String>>> conditionsOf(AgentSpec spec) {
		Map<String, List<List<String>>> conditions = new LinkedHashMap<>();
		for (ActionStepSpec step : spec.steps()) {
			conditions.put(step.name(), List.of(step.pre(), step.post()));
		}
		return conditions;
	}

	// The shipped specs declare no planner conditions, so this probe names some or the
	// condition assertion is vacuous.
	private static AgentSpec specNamingConditions() {
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "assemble", "Assemble the spec",
				List.of("ProcessScope"), "AgentSpecJson", "Assemble from {{processScope.content}}",
				List.of("planScopeDeclared"), List.of("jsonWellFormed"), null, null, null, null, List.of());
		return new AgentSpec(new AgentSpecManifest("condition-probe", "1.0.0"),
				GoalStepSpec.exportedGoal("specDrafted", "A spec was drafted", "AgentSpecJson"), List.of(step),
				List.of());
	}

	/**
	 * The three specs deploy as one scope rather than three agents, which is what lets
	 * one plan chain across the hand-off types.
	 */
	@Test
	void theThreeBuilderSpecsDeployAsASingleScopeHoldingEveryStepAndGoalOfAllThree() throws IOException {
		MultiAgentSpec multiAgentSpec = builderProcess();
		Deployment deployed = deploy(multiAgentSpec);

		assertThat(deployed.scopes()).as("three specs, one scope — not one agent per spec").hasSize(1);

		List<String> stepNames = new ArrayList<>();
		List<String> goalNames = new ArrayList<>();
		for (AgentSpec spec : multiAgentSpec.agents()) {
			spec.steps().forEach((step) -> stepNames.add(step.name()));
			goalNames.add(spec.goal().name());
		}
		assertThat(stepNames).as("the three specs share no step name").doesNotHaveDuplicates();
		assertThat(deployed.actionNames()).as("every step of all three specs compiled into the one scope")
			.containsExactlyInAnyOrderElementsOf(stepNames);
		assertThat(goalNames).as("the three specs export distinct goals").doesNotHaveDuplicates();
		assertThat(deployed.scopeGoalNames()).as("every spec's goal is callable from the one scope")
			.containsExactlyInAnyOrderElementsOf(goalNames);
	}

	@Test
	void theImprovementOperatorLeavesTheAgentOrderAndTheGoalTheDeployRunsUnchanged() throws IOException {
		MultiAgentSpec parent = builderProcess();
		MultiAgentSpec candidate = mutated(parent);

		assertThat(agentNamesOf(candidate)).as("candidate agent order, after every spec was refined")
			.isEqualTo(agentNamesOf(parent));
		assertThat(candidate.agents()).as("no spec was dropped or duplicated").hasSameSizeAs(parent.agents());

		Deployment parentDeployment = deploy(parent);
		Deployment candidateDeployment = deploy(candidate);
		assertThat(candidateDeployment.entryGoal())
			.as("the entry goal is derived from the last spec, so it moves " + "with the order — and it did not move")
			.isEqualTo(parentDeployment.entryGoal());
		assertThat(parentDeployment.entryGoal())
			.as("the entry goal the deploy runs is the last spec's own goal, which is why it is order-derived")
			.isEqualTo(load(SPEC_NAMES.get(SPEC_NAMES.size() - 1)).goal().name());
		assertEveryPromptRewritten(parent, candidate);
	}

	/**
	 * Keeps the ordering claim above from being a tautology: {@code withAgents} — the
	 * only method that changes the order, and one neither {@code improve/} nor
	 * {@code eval/} calls — does move the deployed entry goal.
	 */
	@Test
	void reorderingTheProcessThroughWithAgentsIsWhatMovesTheDeployedEntryGoal() throws IOException {
		MultiAgentSpec parent = builderProcess();
		List<AgentSpec> reversed = new ArrayList<>(parent.agents());
		Collections.reverse(reversed);
		MultiAgentSpec reordered = parent.withAgents(reversed);

		assertThat(agentNamesOf(reordered)).as("withAgents really did reorder the process")
			.isEqualTo(agentNamesOf(parent).reversed());

		assertThat(deploy(reordered).entryGoal()).as("the deploy reads the order, so a reorder is observable")
			.isNotEqualTo(deploy(parent).entryGoal());
	}

	@Test
	void theOperatorRewritesPromptsAndCarriesPreAndPostThroughUnchanged() throws IOException {
		AgentSpec named = specNamingConditions();
		AgentSpec namedCandidate = mutated(new MultiAgentSpec("probe", List.of(named))).agents().get(0);

		assertThat(named.steps().get(0).pre()).as("control: this spec's steps do name conditions").isNotEmpty();
		assertThat(named.steps().get(0).post()).as("control: this spec's steps do name conditions").isNotEmpty();
		assertThat(conditionsOf(namedCandidate)).as("conditions of the rewritten probe spec")
			.isEqualTo(conditionsOf(named));
		assertThat(promptsOf(namedCandidate)).as("and its prompt was rewritten anyway")
			.isEqualTo(Map.of("assemble", REWRITTEN + promptsOf(named).get("assemble")));

		MultiAgentSpec parent = builderProcess();
		MultiAgentSpec candidate = mutated(parent);
		for (int i = 0; i < parent.agents().size(); i++) {
			AgentSpec before = parent.agents().get(i);
			AgentSpec after = candidate.agents().get(i);

			assertThat(conditionsOf(after)).as("pre/post of every step of %s", before.name())
				.isEqualTo(conditionsOf(before));
			assertThat(after.steps().stream().flatMap((step) -> step.pre().stream()))
				.as("%s declares no preconditions at all", before.name())
				.isEmpty();
			assertThat(after.steps().stream().flatMap((step) -> step.post().stream()))
				.as("%s declares no postconditions at all", before.name())
				.isEmpty();
		}
		assertEveryPromptRewritten(parent, candidate);
	}

	/**
	 * Premise for the claims above: an unchanged order or condition list is a survivor of
	 * work that was done, not the trace of a call that did nothing.
	 */
	private static void assertEveryPromptRewritten(MultiAgentSpec parent, MultiAgentSpec candidate) {
		assertThat(candidate.agents()).as("one candidate per spec").hasSameSizeAs(parent.agents());
		for (int i = 0; i < parent.agents().size(); i++) {
			AgentSpec before = parent.agents().get(i);
			AgentSpec after = candidate.agents().get(i);
			Map<String, String> expected = new LinkedHashMap<>();
			promptsOf(before).forEach((step, prompt) -> expected.put(step, REWRITTEN + prompt));

			assertThat(promptsOf(after))
				.as("every prompt of every step of %s was rewritten by the operator", before.name())
				.isEqualTo(expected);
		}
	}

}
