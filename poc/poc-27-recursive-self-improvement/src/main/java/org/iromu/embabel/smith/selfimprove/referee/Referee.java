/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.referee;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.iromu.embabel.smith.builder.eval.AgentSpecInvoker;
import org.iromu.embabel.smith.builder.eval.InvokerFactory;
import org.iromu.embabel.smith.builder.improve.GateChain;
import org.iromu.embabel.smith.builder.improve.GateResult;
import org.iromu.embabel.smith.common.model.AgentSpec;

/**
 * The referee: the product's own gate over the frozen task set, run in a process started
 * by hand.
 *
 * @author Ivan Rodriguez
 */
public final class Referee {

	/** Where the frozen task files live, relative to the module's resources directory. */
	public static final Path TASKS = Path.of("benchmark", "tasks");

	/**
	 * The recorded baseline the outer loop compares against; task 2.4 of the change
	 * produces it.
	 */
	public static final Path BASELINE = Path.of("evidence", "baseline.json");

	/** The measured repeat-to-repeat noise floor; task 2.5 of the change produces it. */
	public static final Path NOISE_FLOOR = Path.of("evidence", "noise-floor.json");

	private final Path resourcesDir;

	private final FrozenTaskSet frozen;

	private final GateChain gate;

	private final InvokerFactory invokerFactory;

	private Referee(Path resourcesDir, FrozenTaskSet frozen, GateChain gate, InvokerFactory invokerFactory) {
		this.resourcesDir = resourcesDir;
		this.frozen = frozen;
		this.gate = gate;
		this.invokerFactory = invokerFactory;
	}

	public static Referee start(Path resourcesDir, Path skillFolder, InvokerFactory invokerFactory) {
		if (skillFolder != null) {
			throw new IllegalStateException("the referee refuses to start with a skill folder (" + skillFolder
					+ "). evidence/MUTABILITY.md fixes the referee-process: it loads no skill folder and opens no"
					+ " script context, so generated script code can never run in the process that grades the"
					+ " candidate that generated it. Scripts run only inside a candidate.");
		}
		FrozenTaskSet frozen = FrozenTaskSet.load(resourcesDir.resolve(TASKS));
		frozen.assertNoRestatedPhrases();
		InvokerFactory recorded = new RecordedInvokerFactory(invokerFactory);
		return new Referee(resourcesDir, frozen, new GateChain(recorded, frozen.toEvalTasks()), recorded);
	}

	/**
	 * Scores one candidate: the full deterministic check over the frozen answers, then
	 * the product's gate over the same answers, with the candidate's own proposed tasks
	 * dropped and recorded.
	 * @param candidate the candidate to score
	 * @param baseline the pass-rate the candidate must strictly beat
	 * @return the report, naming the tasks scored, the tasks failed, and the tasks
	 * excluded
	 */
	public RefereeReport score(Candidate candidate, double baseline) {
		List<String> answers = answersFor(candidate);
		List<String> excluded = candidate.proposedTaskIds();
		GateResult result = this.gate.gate(candidate.spec(), baseline);
		return new RefereeReport(candidate.name(), result.gated(), result.stage(), result.reasons(), result.score(),
				this.frozen.score(answers), this.frozen.failedTaskIds(answers), this.frozen.ids(), excluded);
	}

	public void assertOuterLoopMayStart() {
		List<String> missing = new ArrayList<>();
		for (Path artifact : List.of(BASELINE, NOISE_FLOOR)) {
			Path file = this.resourcesDir.resolve(artifact);
			if (!Files.isRegularFile(file)) {
				missing.add(artifact + " (looked for at " + file + ")");
			}
		}
		if (!missing.isEmpty()) {
			throw new IllegalStateException("the outer loop may not start: no baseline is recorded for the frozen"
					+ " task set and no noise floor was measured before tuning. Missing " + missing
					+ ". An improvement claimed against an unrecorded baseline is the self-grading this POC exists"
					+ " to prevent, so record them first (tasks 2.4 and 2.5).");
		}
	}

	/**
	 * The frozen set the referee scores against.
	 * @return the task set
	 */
	public FrozenTaskSet frozen() {
		return this.frozen;
	}

	private List<String> answersFor(Candidate candidate) {
		AgentSpecInvoker invoker = this.invokerFactory.invokerFor(candidate.spec());
		return this.frozen.tasks().stream().map((task) -> invoker.invoke(task.prompt())).toList();
	}

	/**
	 * Records a candidate's answers per prompt so the gate's re-eval and the frozen check
	 * read the same run of the candidate. The cache is keyed on the pack, so two calls
	 * asking for the same pack's invoker — the referee's own pass and the gate's — share
	 * one recording.
	 */
	private static final class RecordedInvokerFactory implements InvokerFactory {

		private final InvokerFactory delegate;

		private final Map<AgentSpec, Map<String, String>> recorded = new LinkedHashMap<>();

		private RecordedInvokerFactory(InvokerFactory delegate) {
			this.delegate = delegate;
		}

		@Override
		public AgentSpecInvoker invokerFor(AgentSpec pack) {
			return recorded(pack, this.delegate.invokerFor(pack));
		}

		@Override
		public AgentSpecInvoker invokerFor(AgentSpec pack, String model) {
			return recorded(pack, this.delegate.invokerFor(pack, model));
		}

		private AgentSpecInvoker recorded(AgentSpec pack, AgentSpecInvoker fresh) {
			Map<String, String> answers = this.recorded.computeIfAbsent(pack, (key) -> new LinkedHashMap<>());
			return (input) -> answers.computeIfAbsent(input, fresh::invoke);
		}

	}

}
