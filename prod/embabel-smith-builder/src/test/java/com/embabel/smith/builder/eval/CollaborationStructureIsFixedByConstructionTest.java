/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.builder.eval;

import com.embabel.agent.core.Action;
import com.embabel.agent.core.Agent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentScope;
import com.embabel.agent.core.DataDictionary;
import com.embabel.agent.core.Goal;
import com.embabel.smith.builder.core.BuilderPackPaths;
import com.embabel.smith.builder.improve.Refiner;
import com.embabel.smith.common.io.AgentSpecReader;
import com.embabel.smith.common.model.ActionStepSpec;
import com.embabel.smith.common.model.AgentSpec;
import com.embabel.smith.common.model.AgentSpecManifest;
import com.embabel.smith.common.model.AgentsPack;
import com.embabel.smith.common.model.GoalStepSpec;
import com.embabel.smith.common.trace.TraceRecord;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Falsifier for "the improvement loop improves collaboration structure": the operator
 * rewrites step prompts only, so neither a process's agent order nor a step's planner
 * conditions is on a surface it can reach. The order is observed through the entry goal
 * the deploy picks. Rationale: docs/architecture/builder.md.
 *
 * @author Ivan Rodriguez
 */
class CollaborationStructureIsFixedByConstructionTest {

	/**
	 * In process order, which the entry-goal assertions read. Read through the class
	 * loader at this module's {@code specs/} resources, so the packs are the ones the
	 * module ships and not whatever directory the run started in.
	 */
	private static final List<String> PACK_NAMES = List.of("builder-single-spec", "builder-process-composition",
			"builder-skill-from-process");

	/**
	 * Marks a prompt the rewriter touched, so "the prompts did change" is checkable. The
	 * lambda answers the two-argument half of {@link PromptRewriter}; {@code Refiner}
	 * calls the three-argument overload, whose default delegates here.
	 */
	private static final String REWRITTEN = "[rewritten] ";

	private static Path packDir(String packName) {
		return BuilderPackPaths.directory(packName);
	}

	private static AgentSpec load(String packName) throws IOException {
		Path dir = packDir(packName);
		assertThat(dir.resolve("manifest.yml")).as("pack directory %s exists on disk", dir).isRegularFile();
		return new AgentSpecReader().read(dir);
	}

	private static AgentsPack builderProcess() throws IOException {
		List<AgentSpec> packs = new ArrayList<>();
		for (String packName : PACK_NAMES) {
			packs.add(load(packName));
		}
		return new AgentsPack("builder-improvement", packs);
	}

	/**
	 * The candidate the loop would produce. {@code improve/} refines one pack at a time
	 * and no shipped code rebuilds a process from refined packs, so this reconstruction —
	 * same packs, same order, parent's manifest — is the minimal faithful one.
	 */
	private static AgentsPack mutated(AgentsPack parent) {
		Refiner refiner = new Refiner((prompt, feedback) -> REWRITTEN + prompt);
		List<AgentSpec> candidates = new ArrayList<>();
		for (AgentSpec pack : parent.agents()) {
			candidates.add(refiner.refine(pack, failedTraces(pack), "test-model").candidate());
		}
		return new AgentsPack(parent.manifest(), candidates);
	}

	/**
	 * Every step marked {@code failed}, which is what asks the rewriter about all of
	 * them.
	 */
	private static List<TraceRecord> failedTraces(AgentSpec pack) {
		List<TraceRecord.StepRecord> steps = pack.steps()
			.stream()
			.map((step) -> new TraceRecord.StepRecord(step.name(), "failed", 12L, "not JSON"))
			.toList();
		return List.of(new TraceRecord("run-1", Instant.now(), null, null, pack.goal().name(),
				"Describe the process of drafting an agent spec", "clef", "standard", steps, false,
				"the goal output was not parseable JSON", null));
	}

	/**
	 * Deploys through the production {@link AgentSpecInvokerFactory} against a mock
	 * platform and reports what the platform was handed. The returned invoker is never
	 * called — that would be a model call.
	 */
	private static Deployment deploy(AgentsPack agentsPack) {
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
		new AgentSpecInvokerFactory(platform).invokerFor(agentsPack);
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

	private static List<String> agentNamesOf(AgentsPack agentsPack) {
		return agentsPack.agents().stream().map(AgentSpec::name).toList();
	}

	private static Map<String, String> promptsOf(AgentSpec pack) {
		Map<String, String> prompts = new LinkedHashMap<>();
		for (ActionStepSpec step : pack.steps()) {
			prompts.put(step.name(), step.prompt());
		}
		return prompts;
	}

	/**
	 * Each step's planner conditions as {@code [pre, post]}. {@code ActionStepSpec}'s
	 * canonical constructor normalizes a null to an empty list, so these are never null.
	 */
	private static Map<String, List<List<String>>> conditionsOf(AgentSpec pack) {
		Map<String, List<List<String>>> conditions = new LinkedHashMap<>();
		for (ActionStepSpec step : pack.steps()) {
			conditions.put(step.name(), List.of(step.pre(), step.post()));
		}
		return conditions;
	}

	/**
	 * The shipped builder packs all declare {@code pre: []} and {@code post: []}, so on
	 * their own they could not tell an operator that preserves conditions from one that
	 * blanks them; this pack names conditions and makes the condition assertion an
	 * assertion.
	 */
	private static AgentSpec packNamingConditions() {
		ActionStepSpec step = new ActionStepSpec(ActionStepSpec.STEP_TYPE, "assemble", "Assemble the spec",
				List.of("ProcessScope"), "AgentSpecJson", "Assemble from {{processScope.content}}",
				List.of("planScopeDeclared"), List.of("jsonWellFormed"), null, null, null, null, List.of());
		return new AgentSpec(new AgentSpecManifest("condition-probe", "1.0.0"),
				GoalStepSpec.exportedGoal("specDrafted", "A spec was drafted", "AgentSpecJson"), List.of(step),
				List.of());
	}

	/**
	 * The three packs deploy as one scope rather than three agents, which is what lets
	 * one plan chain across the hand-off types.
	 */
	@Test
	void theThreeBuilderPacksDeployAsASingleScopeHoldingEveryStepAndGoalOfAllThree() throws IOException {
		AgentsPack agentsPack = builderProcess();
		Deployment deployed = deploy(agentsPack);

		assertThat(deployed.scopes()).as("three packs, one scope — not one agent per pack").hasSize(1);

		List<String> stepNames = new ArrayList<>();
		List<String> goalNames = new ArrayList<>();
		for (AgentSpec pack : agentsPack.agents()) {
			pack.steps().forEach((step) -> stepNames.add(step.name()));
			goalNames.add(pack.goal().name());
		}
		assertThat(stepNames).as("the three packs share no step name").doesNotHaveDuplicates();
		assertThat(deployed.actionNames()).as("every step of all three packs compiled into the one scope")
			.containsExactlyInAnyOrderElementsOf(stepNames);
		assertThat(goalNames).as("the three packs export distinct goals").doesNotHaveDuplicates();
		assertThat(deployed.scopeGoalNames()).as("every pack's goal is callable from the one scope")
			.containsExactlyInAnyOrderElementsOf(goalNames);
	}

	/**
	 * The candidate's agent list is the parent's, in order, and so is the entry goal the
	 * deploy runs ({@code entryGoalName} takes the last agent's). The mutation is real —
	 * every prompt carries the rewriter's mark — so the order survived an operator that
	 * was given work.
	 */
	@Test
	void theImprovementOperatorLeavesTheAgentOrderAndTheGoalTheDeployRunsUnchanged() throws IOException {
		AgentsPack parent = builderProcess();
		AgentsPack candidate = mutated(parent);

		assertThat(agentNamesOf(candidate)).as("candidate agent order, after every pack was refined")
			.isEqualTo(agentNamesOf(parent));
		assertThat(candidate.agents()).as("no pack was dropped or duplicated").hasSameSizeAs(parent.agents());

		Deployment parentDeployment = deploy(parent);
		Deployment candidateDeployment = deploy(candidate);
		assertThat(candidateDeployment.entryGoal())
			.as("the entry goal is derived from the last pack, so it moves " + "with the order — and it did not move")
			.isEqualTo(parentDeployment.entryGoal());
		assertThat(parentDeployment.entryGoal())
			.as("the entry goal the deploy runs is the last pack's own goal, which is why it is order-derived")
			.isEqualTo(load(PACK_NAMES.get(PACK_NAMES.size() - 1)).goal().name());
		assertEveryPromptRewritten(parent, candidate);
	}

	/**
	 * Keeps the ordering claim above from being a tautology: {@code withAgents} — the
	 * only method that changes the order, and one neither {@code improve/} nor
	 * {@code eval/} calls — does move the deployed entry goal.
	 */
	@Test
	void reorderingTheProcessThroughWithAgentsIsWhatMovesTheDeployedEntryGoal() throws IOException {
		AgentsPack parent = builderProcess();
		List<AgentSpec> reversed = new ArrayList<>(parent.agents());
		Collections.reverse(reversed);
		AgentsPack reordered = parent.withAgents(reversed);

		assertThat(agentNamesOf(reordered)).as("withAgents really did reorder the process")
			.isEqualTo(agentNamesOf(parent).reversed());

		assertThat(deploy(reordered).entryGoal()).as("the deploy reads the order, so a reorder is observable")
			.isNotEqualTo(deploy(parent).entryGoal());
	}

	/**
	 * The synthetic pack carries the claim (its conditions are named); the shipped packs
	 * carry the absence (they declare none, so there is nothing there for an operator to
	 * lose). An operator that edited a condition name would surface at deploy, not in
	 * {@code AgentSpecValidator}, which never reads either field.
	 */
	@Test
	void theOperatorRewritesPromptsAndCarriesPreAndPostThroughUnchanged() throws IOException {
		AgentSpec named = packNamingConditions();
		AgentSpec namedCandidate = mutated(new AgentsPack("probe", List.of(named))).agents().get(0);

		assertThat(named.steps().get(0).pre()).as("control: this pack's steps do name conditions").isNotEmpty();
		assertThat(named.steps().get(0).post()).as("control: this pack's steps do name conditions").isNotEmpty();
		assertThat(conditionsOf(namedCandidate)).as("conditions of the rewritten probe pack")
			.isEqualTo(conditionsOf(named));
		assertThat(promptsOf(namedCandidate)).as("and its prompt was rewritten anyway")
			.isEqualTo(Map.of("assemble", REWRITTEN + promptsOf(named).get("assemble")));

		AgentsPack parent = builderProcess();
		AgentsPack candidate = mutated(parent);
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
	private static void assertEveryPromptRewritten(AgentsPack parent, AgentsPack candidate) {
		assertThat(candidate.agents()).as("one candidate per pack").hasSameSizeAs(parent.agents());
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
