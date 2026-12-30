/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.embabel.agent.api.common.ranking.Ranker;
import com.embabel.agent.api.event.AgenticEventListener;
import com.embabel.agent.core.Agent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.Budget;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import org.iromu.embabel.smith.runtime.core.GoalNotFoundException;
import org.iromu.embabel.smith.runtime.core.IngestedSource;
import org.iromu.embabel.smith.runtime.core.LifecycleBlockedException;
import org.iromu.embabel.smith.runtime.core.RunOutcome;
import org.iromu.embabel.smith.runtime.core.RunPosture;
import org.iromu.embabel.smith.runtime.core.RuntimeCore;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.runtime.core.TrustTierBlockedException;
import org.iromu.embabel.smith.runtime.trace.JsonlTraceStore;
import org.iromu.embabel.smith.runtime.trace.TraceRecorder;
import org.iromu.embabel.smith.specformat.model.Presentation;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.iromu.embabel.smith.trace.TraceStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;

// A plain class rather than a Spring bean, so the CLI and the studio can both embed it.
public class AgentSpecRunService {

	private static final Logger log = LoggerFactory.getLogger(AgentSpecRunService.class);

	private final RuntimeCore core;

	private final TraceRecorder recorder;

	// Same object core enforces, from the same constructor argument, so the posture line
	// cannot drift from it.
	private final Budget budget;

	/**
	 * What this boot was told about its checkers and what its platform's tool-loop bean
	 * states; null for a host that never looked, which the posture line says rather than
	 * guesses.
	 */
	private final RunPosture.Configured bootConfig;

	// Null keeps the multi-goal refusal: a boot without the ranker bean cannot choose.
	private final Ranker ranker;

	/**
	 * Uses the default trace store ({@code ~/.embabel-smith/traces/runs.jsonl}).
	 * @param platform the booted agent platform
	 */
	public AgentSpecRunService(AgentPlatform platform) {
		this(platform, JsonlTraceStore.defaultPath());
	}

	public AgentSpecRunService(AgentPlatform platform, Ranker ranker) {
		this(platform, new JsonlTraceStore(JsonlTraceStore.defaultPath()), null, null, null, ranker);
	}

	public AgentSpecRunService(AgentPlatform platform, Ranker ranker, String skillsDir) {
		this(platform, new JsonlTraceStore(JsonlTraceStore.defaultPath()), null, null, null, ranker, skillsDir);
	}

	/**
	 * JSONL traces at {@code traceFile} — the CLI {@code --trace-dir} path.
	 * @param platform the booted agent platform
	 * @param traceFile the JSONL trace file
	 */
	public AgentSpecRunService(AgentPlatform platform, Path traceFile) {
		this(platform, new JsonlTraceStore(traceFile));
	}

	public AgentSpecRunService(AgentPlatform platform, Path traceFile, SkillScriptExecutionEngine scriptEngine) {
		this(platform, traceFile, scriptEngine, null);
	}

	public AgentSpecRunService(AgentPlatform platform, Path traceFile, SkillScriptExecutionEngine scriptEngine,
			Budget budget) {
		this(platform, traceFile, scriptEngine, budget, null);
	}

	public AgentSpecRunService(AgentPlatform platform, Path traceFile, SkillScriptExecutionEngine scriptEngine,
			Budget budget, RunPosture.Configured bootConfig) {
		this(platform, new JsonlTraceStore(traceFile), scriptEngine, budget, bootConfig);
	}

	public AgentSpecRunService(AgentPlatform platform, TraceStore traceStore) {
		this(platform, traceStore, (SkillScriptExecutionEngine) null);
	}

	public AgentSpecRunService(AgentPlatform platform, TraceStore traceStore, Ranker ranker) {
		this(platform, traceStore, null, null, null, ranker);
	}

	public AgentSpecRunService(AgentPlatform platform, TraceStore traceStore, Ranker ranker, String skillsDir) {
		this(platform, traceStore, null, null, null, ranker, skillsDir);
	}

	public AgentSpecRunService(AgentPlatform platform, TraceStore traceStore, SkillScriptExecutionEngine scriptEngine) {
		this(platform, traceStore, scriptEngine, null);
	}

	public AgentSpecRunService(AgentPlatform platform, TraceStore traceStore, SkillScriptExecutionEngine scriptEngine,
			Budget budget) {
		this(platform, traceStore, scriptEngine, budget, null);
	}

	public AgentSpecRunService(AgentPlatform platform, TraceStore traceStore, SkillScriptExecutionEngine scriptEngine,
			Budget budget, RunPosture.Configured bootConfig) {
		this(platform, traceStore, scriptEngine, budget, bootConfig, null);
	}

	public AgentSpecRunService(AgentPlatform platform, TraceStore traceStore, SkillScriptExecutionEngine scriptEngine,
			Budget budget, RunPosture.Configured bootConfig, Ranker ranker) {
		this(platform, traceStore, scriptEngine, budget, bootConfig, ranker, null);
	}

	public AgentSpecRunService(AgentPlatform platform, TraceStore traceStore, SkillScriptExecutionEngine scriptEngine,
			Budget budget, RunPosture.Configured bootConfig, Ranker ranker, String skillsDir) {
		this.core = new RuntimeCore(platform, scriptEngine, budget, skillsDir);
		this.recorder = new TraceRecorder(traceStore);
		this.budget = (budget != null) ? budget : Budget.DEFAULT;
		this.bootConfig = bootConfig;
		this.ranker = ranker;
	}

	// Ingest deploys but does not gate — the tier bites at the run the ranking leads to.
	public Agent ingest(String sourceUri) {
		ResolvedSpecSource resolved = SpecSource.parse(sourceUri).resolve();
		return this.core.ingest(resolved).agent();
	}

	public RunResult run(String sourceUri, String goal, String input, String plannerOverride, TrustTier tier) {
		return run(sourceUri, goal, input, plannerOverride, tier, null);
	}

	public RunResult run(String sourceUri, String goal, String input, String plannerOverride, TrustTier tier,
			String model) {
		return run(sourceUri, goal, input, plannerOverride, tier, model, null);
	}

	// A listener hears the run's own process events while it runs — a host rendering the
	// run live gets its progress from the run itself, not from polling its result.
	public RunResult run(String sourceUri, String goal, String input, String plannerOverride, TrustTier tier,
			String model, AgenticEventListener listener) {
		return run(sourceUri, goal, input, plannerOverride, tier, model, null, listener);
	}

	public RunResult run(String sourceUri, String goal, String input, String plannerOverride, TrustTier tier,
			String model, String role, AgenticEventListener listener) {
		String effectiveInput = (input != null) ? input : "";
		ResolvedSpecSource resolved = null;
		IngestedSource ingested = null;
		String effectiveGoal = goal;
		RunOutcome outcome;
		try {
			resolved = SpecSource.parse(sourceUri).resolve();
			ingested = this.core.ingest(resolved, model, role);
			// Before anything executes, not with the report lines: a run that hangs,
			// burns sixty-second
			// timeouts, or is refused by its own tier never reaches the report — and
			// these defaults are
			// exactly what such a run's reader cannot see.
			announce(ingested, tier);
			effectiveGoal = chooseGoal(ingested, goal, effectiveInput);
			try {
				outcome = this.core.run(ingested, effectiveGoal, effectiveInput, plannerOverride, tier, listener);
			}
			catch (GoalNotFoundException | LifecycleBlockedException | TrustTierBlockedException ex) {
				outcome = RunOutcome.failed(ex.getMessage());
			}
		}
		catch (RuntimeException ex) {
			// resolution, ingestion, or goal selection failed before the run — still a
			// run attempt
			outcome = RunOutcome.failed(ex.getMessage());
		}

		TraceRecord record = safeRecord(sourceUri, resolved, ingested, effectiveGoal, effectiveInput, tier, outcome);
		return new RunResult(outcome.success(), outcome.output(), outcome.outputJson(), outcome.error(), record,
				reportLines(ingested, outcome), presentationFor(ingested, effectiveGoal));
	}

	// The spec's presentation declaration for the goal that ran, resolved from the
	// ingested source rather than re-resolved by a host: a host rendering the run (the
	// A2UI surface) renders the flow the spec declared. Null carries the default
	// presentation — a goal no installed spec exports has no declaration, and the run's
	// own trace still renders it.
	private static Presentation presentationFor(IngestedSource ingested, String goal) {
		if ((ingested == null) || (goal == null) || goal.isBlank()) {
			return null;
		}
		try {
			return ingested.specForGoal(goal).presentation();
		}
		catch (GoalNotFoundException ex) {
			return null;
		}
	}

	// Stderr so the goal's output stays the only thing on stdout. Before execution
	// because these are
	// defaults, and a default is worth knowing while a different choice is still open —
	// including to a run
	// that never finishes.
	private void announce(IngestedSource ingested, TrustTier tier) {
		for (String line : RunPosture.lines(ingested, tier, this.budget, this.bootConfig)) {
			System.err.println("[embabel-smith] " + line);
		}
	}

	// A spec's manifest.defaultPlanner and a run's --planner are both live settings;
	// printing only the
	// strategy leaves the reader to diff the two files to learn which one won.
	private static List<String> reportLines(IngestedSource ingested, RunOutcome outcome) {
		List<String> noticed = (ingested != null) ? ingested.report().lines() : List.of();
		if (outcome.plannerChoice() == null) {
			return noticed;
		}
		List<String> lines = new ArrayList<>(noticed);
		lines.add(outcome.plannerChoice().describe());
		return List.copyOf(lines);
	}

	// Tracing observes, never intervenes: a trace-write failure must not change the run's
	// result.
	private TraceRecord safeRecord(String sourceUri, ResolvedSpecSource resolved, IngestedSource ingested, String goal,
			String input, TrustTier tier, RunOutcome outcome) {
		try {
			return this.recorder.record(sourceUri, resolved, ingested, goal, input, tier, outcome);
		}
		catch (RuntimeException ex) {
			log.warn("Trace record for goal '{}' of {} was not written", goal, sourceUri, ex);
			return null;
		}
	}

	// The engine's choice for a message that names no goal: the source's goals are the
	// deployed agent's own Goal objects — Named and Described, so they rank as they are.
	// A boot without the ranker bean keeps the refusal.
	String chooseGoal(IngestedSource ingested, String picked, String input) {
		if ((picked != null) && !picked.isBlank()) {
			return picked;
		}
		var goals = ingested.goalNames();
		if (goals.size() == 1) {
			return goals.get(0);
		}
		if (this.ranker == null) {
			throw new IllegalStateException(
					"The source exports multiple goals: " + goals + ". Name one explicitly to run it.");
		}
		var ranked = this.ranker.rank("goal", input, ingested.agent().getGoals()).rankings();
		if (ranked.isEmpty()) {
			throw new IllegalStateException("The engine ranked none of the source's goals for the message");
		}
		var choice = ranked.get(0);
		log.info("No goal named for the message; the engine ranked the source's goals and chose '{}' (score {})",
				choice.getMatch().getName(), choice.getScore());
		return choice.getMatch().getName();
	}

	public record RunResult(boolean success, String output, JsonNode outputJson, String error, TraceRecord trace,
			List<String> notes, Presentation presentation) {

		public RunResult {
			notes = List.copyOf(notes);
		}

		public RunResult(boolean success, String output, String error, TraceRecord trace) {
			this(success, output, null, error, trace, List.of(), null);
		}

		public RunResult(boolean success, String output, String error, TraceRecord trace, List<String> notes,
				Presentation presentation) {
			this(success, output, null, error, trace, notes, presentation);
		}
	}

}
