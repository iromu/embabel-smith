/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.improve;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.iromu.embabel.smith.builder.improve.PendingCandidate;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleState;
import org.iromu.embabel.smith.builder.lifecycle.SpecContentHash;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.trace.TraceRecord;

/** Shared fixtures for the self-improvement-loop tests. */
final class TestFixtures {

	private TestFixtures() {
	}

	/**
	 * A valid spec: an exported goal and one action step per name, framework I/O types
	 * only, and a prompt that interpolates the {@code UserInput} each step declares — a
	 * step that names none of its declared inputs cannot reach the model and now fails
	 * validation.
	 */
	static AgentSpec spec(String name, String... stepNames) {
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"),
				GoalStepSpec.exportedGoal(name, "goal " + name, "BackgroundMessage"), steps(name, stepNames),
				List.of());
	}

	/** A valid spec whose single step carries a custom (possibly unsafe) prompt. */
	static AgentSpec specWithPrompt(String name, String stepName, String prompt) {
		List<ActionStepSpec> steps = List
			.of(new ActionStepSpec(ActionStepSpec.STEP_TYPE, stepName, "step " + stepName, List.of("UserInput"),
					"BackgroundMessage", prompt + " {{userInput.content}}", null, null, null, null, null, null, null));
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"),
				GoalStepSpec.exportedGoal(name, "goal " + name, "BackgroundMessage"), steps, List.of());
	}

	private static List<ActionStepSpec> steps(String name, String... stepNames) {
		List<ActionStepSpec> out = new ArrayList<>();
		for (String step : stepNames) {
			out.add(ActionStepSpec.action(step, "step " + step, List.of("UserInput"), "BackgroundMessage",
					"perform " + step + " carefully {{userInput.content}}"));
		}
		return out;
	}

	/**
	 * A sidecar for a spec at a given baseline and state (content hash computed from the
	 * spec).
	 */
	static LifecycleMetadata sidecar(AgentSpec spec, double baseline, LifecycleState state) {
		return new LifecycleMetadata(SpecContentHash.of(spec), baseline, state, Instant.now().toString());
	}

	/** A failed, non-tier-block trace for the named spec, with the given step records. */
	static TraceRecord failedTrace(String runId, String spec, String input, TraceRecord.StepRecord... steps) {
		return trace(runId, spec, input, false, "run failed", steps);
	}

	/** A successful trace for the named spec. */
	static TraceRecord okTrace(String runId, String spec, String input, TraceRecord.StepRecord... steps) {
		return trace(runId, spec, input, true, null, steps);
	}

	/** A trust-tier block trace (failed, no executed steps). */
	static TraceRecord tierBlockTrace(String runId, String spec, String input) {
		return trace(runId, spec, input, false, "Run blocked by trust tier: untrusted", new TraceRecord.StepRecord[0]);
	}

	/** A lifecycle block trace — the spec was retired (failed, no executed steps). */
	static TraceRecord lifecycleBlockTrace(String runId, String spec, String input) {
		return trace(runId, spec, input, false,
				"Run blocked by lifecycle state: goal 'x' is exported only by the retired agent specification '" + spec
						+ "'",
				new TraceRecord.StepRecord[0]);
	}

	private static TraceRecord trace(String runId, String spec, String input, boolean success, String error,
			TraceRecord.StepRecord... steps) {
		return new TraceRecord(runId, Instant.now(), new TraceRecord.SourceRef("folder:/tmp", null, null),
				new TraceRecord.SpecRef(spec, "hash"), spec, input, "GOAP", "trusted", List.of(steps), success, error,
				success ? "ok" : null);
	}

	static TraceRecord.StepRecord step(String name, String status, String outputExcerpt) {
		return new TraceRecord.StepRecord(name, status, 10, outputExcerpt);
	}

	/** A pending candidate for approval-queue tests. */
	static PendingCandidate candidate(String id, String specName) {
		AgentSpec spec = spec(specName, "s1");
		LifecycleMetadata proposed = sidecar(spec, 1.0, LifecycleState.ACTIVE);
		return new PendingCandidate(id, specName, spec, proposed, 1.0, 0.5, null, List.of(), "rewrote prompts of: s1");
	}

}
