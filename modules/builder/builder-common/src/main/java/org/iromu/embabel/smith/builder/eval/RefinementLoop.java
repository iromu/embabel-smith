/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.eval;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.iromu.embabel.smith.builder.BuildObserver;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.validation.AgentSpecValidator;

public class RefinementLoop {

	private final InvokerFactory invokerFactory;

	private final PromptRewriter rewriter;

	private final List<EvalTask> tasks;

	private final double scoreGate;

	private final int maxRefine;

	private final String model;

	private final BuildObserver observer;

	private final AgentSpecValidator validator = new AgentSpecValidator();

	public RefinementLoop(InvokerFactory invokerFactory, PromptRewriter rewriter, List<EvalTask> tasks,
			double scoreGate, int maxRefine) {
		this(invokerFactory, rewriter, tasks, scoreGate, maxRefine, null);
	}

	public RefinementLoop(InvokerFactory invokerFactory, PromptRewriter rewriter, List<EvalTask> tasks,
			double scoreGate, int maxRefine, String model) {
		this(invokerFactory, rewriter, tasks, scoreGate, maxRefine, model, BuildObserver.NOOP);
	}

	public RefinementLoop(InvokerFactory invokerFactory, PromptRewriter rewriter, List<EvalTask> tasks,
			double scoreGate, int maxRefine, String model, BuildObserver observer) {
		this.invokerFactory = invokerFactory;
		this.rewriter = rewriter;
		this.tasks = (tasks != null) ? List.copyOf(tasks) : List.of();
		this.scoreGate = scoreGate;
		this.maxRefine = Math.max(0, maxRefine);
		this.model = model;
		this.observer = (observer != null) ? observer : BuildObserver.NOOP;
	}

	public RefinementOutcome refine(AgentSpec initial) {
		AgentSpec current = initial;
		double score = 0.0;
		List<String> failures = List.of();
		int refinements = 0;
		for (int round = 0; round <= this.maxRefine; round++) {
			AgentSpecInvoker invoker = this.invokerFactory.invokerFor(current, this.model, this.observer);
			List<String> outputs = new ArrayList<>();
			for (EvalTask task : this.tasks) {
				this.observer.event("eval", "eval task '" + task.name() + "'");
				outputs.add(invoker.invoke(task.input()));
			}
			failures = EvalScorer.failingTasks(this.tasks, outputs);
			score = EvalScorer.score(this.tasks, outputs);
			this.observer.event("eval", "round " + (round + 1) + ": score " + String.format(Locale.ROOT, "%.3f", score)
					+ (failures.isEmpty() ? " — gate met" : " — failing: " + String.join(", ", failures)));
			if (score >= this.scoreGate) {
				break; // gate met
			}
			if (round == this.maxRefine) {
				break; // iteration bound reached
			}
			current = rewriteTerminalPrompt(current, failures);
			refinements++;
		}
		return new RefinementOutcome(current, score, refinements, failures, score >= this.scoreGate);
	}

	private AgentSpec rewriteTerminalPrompt(AgentSpec spec, List<String> failures) {
		ActionStepSpec terminal = terminalAction(spec);
		if (terminal == null) {
			return spec;
		}
		// Ahead of the rewrite on purpose: the studio pulses this step while the new
		// prompt streams,
		// and an event fired after the call would name the step once its tokens are
		// already done.
		this.observer.event("eval", "rewriting step '" + terminal.name() + "' with the eval feedback");
		String newPrompt = this.rewriter.rewrite(terminal.prompt(), "Eval failures: " + describeFailures(failures),
				this.model);
		ActionStepSpec revised = new ActionStepSpec(terminal.stepType(), terminal.name(), terminal.description(),
				terminal.inputTypeNames(), terminal.outputTypeName(), newPrompt, terminal.pre(), terminal.post(),
				terminal.cost(), terminal.value(), terminal.canRerun(), terminal.nullable(), terminal.toolGroups(),
				terminal.references(), terminal.llm(), terminal.tools(), terminal.subagents(), terminal.guardrails());
		List<ActionStepSpec> steps = spec.steps()
			.stream()
			.map((s) -> (s.name().equals(terminal.name())) ? revised : s)
			.toList();
		AgentSpec candidate = new AgentSpec(spec.manifest(), spec.goal(), spec.presentation(), steps, spec.formSteps(),
				spec.types(), spec.guardrails());
		return this.validator.validate(candidate).isValid() ? candidate : spec;
	}

	private String describeFailures(List<String> failingTaskNames) {
		List<String> lines = new ArrayList<>();
		for (String name : failingTaskNames) {
			EvalTask task = this.tasks.stream().filter((t) -> t.name().equals(name)).findFirst().orElse(null);
			if (task == null) {
				lines.add(name);
			}
			else {
				lines.add(task.name() + ": input '" + task.input() + "' — expected output to contain '"
						+ task.expected() + "'");
			}
		}
		return String.join("; ", lines);
	}

	private ActionStepSpec terminalAction(AgentSpec spec) {
		if (spec.steps().isEmpty()) {
			return null;
		}
		String goalOutput = (spec.goal() != null) ? spec.goal().outputTypeName() : null;
		return spec.steps()
			.stream()
			.filter((s) -> goalOutput != null && goalOutput.equals(s.outputTypeName()))
			.reduce((a, b) -> b)
			.orElseGet(() -> spec.steps().get(spec.steps().size() - 1));
	}

}
