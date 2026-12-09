/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.Budget;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import com.embabel.smith.common.model.Presentation;
import com.embabel.smith.common.trace.TraceRecord;
import com.embabel.smith.common.trace.TraceStore;
import com.embabel.smith.runtime.core.GoalNotFoundException;
import com.embabel.smith.runtime.core.IngestedSource;
import com.embabel.smith.runtime.core.LifecycleBlockedException;
import com.embabel.smith.runtime.core.RunOutcome;
import com.embabel.smith.runtime.core.RunPosture;
import com.embabel.smith.runtime.core.RuntimeCore;
import com.embabel.smith.runtime.core.TrustTier;
import com.embabel.smith.runtime.core.TrustTierBlockedException;
import com.embabel.smith.runtime.trace.JsonlTraceStore;
import com.embabel.smith.runtime.trace.TraceRecorder;
import com.embabel.smith.specsource.ResolvedSpecSource;
import com.embabel.smith.specsource.SpecSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The product run service: source URI in, run outcome (plus its trace record) out.
 *
 * Plain class rather than a Spring bean so the CLI and the studio can both embed it.
 *
 * @author Ivan Rodriguez
 */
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

	/**
	 * Uses the default trace store ({@code ~/.smith/traces/runs.jsonl}).
	 * @param platform the booted agent platform
	 */
	public AgentSpecRunService(AgentPlatform platform) {
		this(platform, JsonlTraceStore.defaultPath());
	}

	/**
	 * JSONL traces at {@code traceFile} — the CLI {@code --trace-dir} path.
	 * @param platform the booted agent platform
	 * @param traceFile the JSONL trace file
	 */
	public AgentSpecRunService(AgentPlatform platform, Path traceFile) {
		this(platform, new JsonlTraceStore(traceFile));
	}

	/**
	 * The engine and nothing else: no trace file of its own, no bounds, no boot config.
	 * @param platform the booted agent platform
	 * @param traceFile the JSONL trace file
	 * @param scriptEngine the engine selected for this host, or {@code null} for none
	 */
	public AgentSpecRunService(AgentPlatform platform, Path traceFile, SkillScriptExecutionEngine scriptEngine) {
		this(platform, traceFile, scriptEngine, null);
	}

	/**
	 * The CLI's shape: trace file, engine, and the bounds its boot read.
	 * @param platform the booted agent platform
	 * @param traceFile the JSONL trace file
	 * @param scriptEngine the engine selected for this host, or {@code null} for none
	 * @param budget the limits this run's platform enforces, or {@code null} for the
	 * platform's own
	 */
	public AgentSpecRunService(AgentPlatform platform, Path traceFile, SkillScriptExecutionEngine scriptEngine,
			Budget budget) {
		this(platform, traceFile, scriptEngine, budget, null);
	}

	/**
	 * The fullest shape, and the one the CLI boots with; the others leave
	 * {@code bootConfig} null.
	 * @param platform the booted agent platform
	 * @param traceFile the JSONL trace file
	 * @param scriptEngine the engine selected for this host, or {@code null} for none
	 * @param budget the limits this run's platform enforces, or {@code null} for the
	 * platform's own
	 * @param bootConfig what the boot was told to install and what its platform's
	 * tool-loop bean states
	 */
	public AgentSpecRunService(AgentPlatform platform, Path traceFile, SkillScriptExecutionEngine scriptEngine,
			Budget budget, RunPosture.Configured bootConfig) {
		this(platform, new JsonlTraceStore(traceFile), scriptEngine, budget, bootConfig);
	}

	/**
	 * For a host with a database-backed or file-backed store of its own, as the studio
	 * selects from storage settings.
	 * @param platform the booted agent platform
	 * @param traceStore the trace store to append records to
	 */
	public AgentSpecRunService(AgentPlatform platform, TraceStore traceStore) {
		this(platform, traceStore, null);
	}

	/**
	 * As above, with the engine a pack's skill scripts run in. The studio and the A2A
	 * starter use the two-argument form, which leaves scripts unoffered; the CLI passes
	 * what its boot selected from {@code smith.tools.scripts.engine}.
	 * @param platform the booted agent platform
	 * @param traceStore the trace store to append records to
	 * @param scriptEngine the engine selected for this host, or {@code null} for none
	 */
	public AgentSpecRunService(AgentPlatform platform, TraceStore traceStore, SkillScriptExecutionEngine scriptEngine) {
		this(platform, traceStore, scriptEngine, null);
	}

	/**
	 * The CLI passes what its boot read from {@code smith.runs.budget.*}; other hosts
	 * pass the platform's own.
	 * @param platform the booted agent platform
	 * @param traceStore the trace store to append records to
	 * @param scriptEngine the engine selected for this host, or {@code null} for none
	 * @param budget the limits this run's platform enforces, or {@code null} for the
	 * platform's own
	 */
	public AgentSpecRunService(AgentPlatform platform, TraceStore traceStore, SkillScriptExecutionEngine scriptEngine,
			Budget budget) {
		this(platform, traceStore, scriptEngine, budget, null);
	}

	/**
	 * The fullest shape, and the one that reports a posture.
	 * @param platform the booted agent platform
	 * @param traceStore the trace store to append records to
	 * @param scriptEngine the engine selected for this host, or {@code null} for none
	 * @param budget the limits this run's platform enforces, or {@code null} for the
	 * platform's own
	 * @param bootConfig what the boot was told to install and what its platform's
	 * tool-loop bean states
	 */
	public AgentSpecRunService(AgentPlatform platform, TraceStore traceStore, SkillScriptExecutionEngine scriptEngine,
			Budget budget, RunPosture.Configured bootConfig) {
		this.core = new RuntimeCore(platform, scriptEngine, budget);
		this.recorder = new TraceRecorder(traceStore);
		this.budget = (budget != null) ? budget : Budget.DEFAULT;
		this.bootConfig = bootConfig;
	}

	/**
	 * A trace record is appended for every run attempt, success or failure.
	 * @param sourceUri the spec source URI ({@code folder:<path>} or
	 * {@code git:<url>[@ref]})
	 * @param goal the goal to run, or {@code null} for the single exported goal
	 * @param input the input bound to the goal's {@code UserInput}
	 * @param plannerOverride an explicit planner name, or {@code null} for the default
	 * @param tier the trust tier the run executes under
	 * @return the run outcome with its trace record
	 */
	public RunResult run(String sourceUri, String goal, String input, String plannerOverride, TrustTier tier) {
		return run(sourceUri, goal, input, plannerOverride, tier, null);
	}

	/**
	 * Runs every action step through one particular LLM instead of the one each step's
	 * own YAML names.
	 * @param sourceUri the spec source URI ({@code folder:<path>} or
	 * {@code git:<url>[@ref]})
	 * @param goal the goal to run, or {@code null} for the single exported goal
	 * @param input the input bound to the goal's {@code UserInput}
	 * @param plannerOverride an explicit planner name, or {@code null} for the default
	 * @param tier the trust tier the run executes under
	 * @param model the LLM every action step should use, or empty for the model each
	 * step's own YAML names
	 * @return the run outcome with its trace record
	 */
	public RunResult run(String sourceUri, String goal, String input, String plannerOverride, TrustTier tier,
			String model) {
		String effectiveInput = (input != null) ? input : "";
		ResolvedSpecSource resolved = null;
		IngestedSource ingested = null;
		String effectiveGoal = goal;
		RunOutcome outcome;
		try {
			resolved = SpecSource.parse(sourceUri).resolve();
			ingested = this.core.ingest(resolved, model);
			// Before anything executes, not with the report lines: a run that hangs,
			// burns sixty-second
			// timeouts, or is refused by its own tier never reaches the report — and
			// these defaults are
			// exactly what such a run's reader cannot see.
			announce(ingested, tier);
			effectiveGoal = (goal != null && !goal.isBlank()) ? goal : singleGoal(ingested);
			try {
				outcome = this.core.run(ingested, effectiveGoal, effectiveInput, plannerOverride, tier);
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
		return new RunResult(outcome.success(), outcome.output(), outcome.error(), record,
				reportLines(ingested, outcome), presentationFor(ingested, effectiveGoal));
	}

	// The pack's presentation declaration for the goal that ran, resolved from the
	// ingested source rather than re-resolved by a host: a host rendering the run (the
	// A2UI surface) renders the flow the pack declared. Null carries the default
	// presentation — a goal no installed pack exports has no declaration, and the run's
	// own trace still renders it.
	private static Presentation presentationFor(IngestedSource ingested, String goal) {
		if ((ingested == null) || (goal == null) || goal.isBlank()) {
			return null;
		}
		try {
			return ingested.packForGoal(goal).presentation();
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
			System.err.println("[smith] " + line);
		}
	}

	// A pack's manifest.defaultPlanner and a run's --planner are both live settings;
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

	private String singleGoal(IngestedSource ingested) {
		var goals = ingested.goalNames();
		if (goals.size() == 1) {
			return goals.get(0);
		}
		throw new IllegalStateException(
				"The source exports multiple goals: " + goals + ". Name one explicitly to run it.");
	}

	/**
	 * The outcome of a run, plus what the ingest had to add.
	 *
	 * @param success whether the goal was achieved
	 * @param output the goal output on success
	 * @param error the failure reason
	 * @param trace the emitted trace record
	 * @param notes what the ingest had to state — refused skill folders, references that
	 * resolved to nothing, the script state in force — which the CLI prints apart from
	 * the goal's own output
	 * @param presentation the pack's presentation declaration for the goal that ran, or
	 * {@code null} for the default presentation — a goal no installed pack exports, or
	 * one whose pack declares nothing, carries no declaration
	 * @author Ivan Rodriguez
	 */
	public record RunResult(boolean success, String output, String error, TraceRecord trace, List<String> notes,
			Presentation presentation) {

		public RunResult {
			notes = List.copyOf(notes);
		}

		/**
		 * For a caller that synthesizes a result, such as a test double standing in for
		 * the service.
		 * @param success whether the goal was achieved
		 * @param output the goal output on success
		 * @param error the failure reason
		 * @param trace the emitted trace record
		 */
		public RunResult(boolean success, String output, String error, TraceRecord trace) {
			this(success, output, error, trace, List.of(), null);
		}
	}

}
