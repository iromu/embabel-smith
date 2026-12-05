/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.builder.improve;

import java.util.ArrayList;
import java.util.List;

import com.embabel.smith.builder.eval.EvalScorer;
import com.embabel.smith.builder.eval.EvalTask;
import com.embabel.smith.builder.eval.InvokerFactory;
import com.embabel.smith.builder.security.AgentSpecSecurityScanner;
import com.embabel.smith.builder.security.ScanReport;
import com.embabel.smith.builder.security.ScanVerdict;
import com.embabel.smith.common.model.AgentSpec;
import com.embabel.smith.common.validation.AgentSpecValidator;

/**
 * The gate a candidate must clear before it may be published: validation, security scan,
 * re-eval, then a strict baseline comparison — cheap-first, so a broken or unsafe
 * candidate never spends eval budget. Rationale:
 * docs/architecture/self-improvement-loop.md §Gate.
 *
 * @author Ivan Rodriguez
 */
public class GateChain {

	private final AgentSpecValidator validator;

	private final AgentSpecSecurityScanner scanner;

	private final InvokerFactory invokerFactory;

	private final List<EvalTask> evalTasks;

	public GateChain(InvokerFactory invokerFactory, List<EvalTask> evalTasks) {
		this(new AgentSpecValidator(), new AgentSpecSecurityScanner(), invokerFactory, evalTasks);
	}

	public GateChain(AgentSpecValidator validator, AgentSpecSecurityScanner scanner, InvokerFactory invokerFactory,
			List<EvalTask> evalTasks) {
		if (evalTasks == null || evalTasks.isEmpty()) {
			throw new IllegalArgumentException("eval tasks must not be empty");
		}
		this.validator = validator;
		this.scanner = scanner;
		this.invokerFactory = invokerFactory;
		this.evalTasks = List.copyOf(evalTasks);
	}

	/**
	 * Runs the gate without triggering failures (a drift-only pass: no failure-fix
	 * fallback).
	 * @param candidate the candidate pack to gate
	 * @param baseline the pack's baseline pass-rate
	 * @return the gate outcome.
	 */
	public GateResult gate(AgentSpec candidate, double baseline) {
		return gate(candidate, baseline, List.of());
	}

	/**
	 * Runs the gate with the triggering production failures threaded in. When the strict
	 * re-eval cannot beat the baseline (the ceiling case), the gate proves the actual
	 * improvement by re-running the candidate on each triggering failure and requiring an
	 * output that is both non-blank and <em>different</em> from the recorded failure (a
	 * candidate that reproduces the same truncated output has not fixed anything).
	 * @param candidate the candidate pack to gate
	 * @param baseline the pack's baseline pass-rate
	 * @param failedInputs the triggering production failures, or null for a drift-only
	 * pass
	 * @return the gate outcome.
	 */
	public GateResult gate(AgentSpec candidate, double baseline, List<FailedInput> failedInputs) {
		return gate(candidate, baseline, failedInputs, null);
	}

	/**
	 * As {@link #gate(AgentSpec, double, List)}, running the re-eval and the failure-fix
	 * re-run through one named LLM.
	 * @param candidate the candidate pack to gate
	 * @param baseline the pack's baseline pass-rate
	 * @param failedInputs the triggering production failures, or null for a drift-only
	 * pass
	 * @param model the LLM the gated re-eval runs on, or empty for the configured default
	 * @return the gate outcome.
	 */
	public GateResult gate(AgentSpec candidate, double baseline, List<FailedInput> failedInputs, String model) {
		// a. D5 validation (cheap, deterministic)
		var validation = this.validator.validate(candidate);
		if (!validation.isValid()) {
			List<String> issues = validation.issues().stream().map((i) -> i.code() + " — " + i.message()).toList();
			return GateResult.reject("validation", issues, null, null);
		}

		// b. security scan (cheap, deterministic) — a critical finding blocks before any
		// eval spend
		ScanReport scan = this.scanner.scan(candidate);
		if (scan.verdict() == ScanVerdict.BLOCK) {
			List<String> findings = scan.findings()
				.stream()
				.map((f) -> f.severity() + " " + f.category() + ": " + f.message() + " [" + f.evidence() + "]")
				.toList();
			return GateResult.reject("security", findings, null, scan);
		}

		// c. re-eval (expensive — only reached by a valid, safe candidate)
		double score = reeval(candidate, model);

		// d. baseline comparison (strict: must beat the baseline) — the primary criterion
		if (score > baseline) {
			return GateResult.pass(score, scan);
		}

		// e. failure-fix fallback (the ceiling case): a built pack is stamped at its
		// build-time score, so a candidate already at the ceiling cannot beat it and is
		// proven instead by re-running the triggering failures. A candidate below the
		// ceiling is failing its own eval tasks — broken, not at the ceiling — so the
		// fallback is withheld.
		if (score >= 1.0 && failedInputs != null && !failedInputs.isEmpty()) {
			List<String> unfixed = failingInputs(candidate, failedInputs, model);
			if (unfixed.isEmpty()) {
				return GateResult.pass(score, scan);
			}
			List<String> reasons = List.of("re-eval " + String.format("%.3f", score) + " does not beat baseline "
					+ String.format("%.3f", baseline) + " and the candidate still fails " + unfixed.size() + " of "
					+ failedInputs.size() + " triggering input(s)");
			return GateResult.reject("baseline", reasons, score, scan);
		}

		List<String> reasons = List.of("re-eval " + String.format("%.3f", score) + " does not beat baseline "
				+ String.format("%.3f", baseline));
		return GateResult.reject("baseline", reasons, score, scan);
	}

	/**
	 * The triggering inputs the candidate has not fixed: those for which it produces no
	 * (blank) output, or output that merely reproduces the recorded failure (the same
	 * truncated output excerpt, so the candidate is repeating the defect rather than
	 * correcting it).
	 * @param candidate the candidate pack to test
	 * @param failedInputs the triggering production failures
	 * @param model the LLM the re-run uses, or empty for the configured default
	 * @return the triggering inputs the candidate has not fixed.
	 */
	private List<String> failingInputs(AgentSpec candidate, List<FailedInput> failedInputs, String model) {
		var invoker = this.invokerFactory.invokerFor(candidate, model);
		List<String> unfixed = new ArrayList<>();
		for (FailedInput failure : failedInputs) {
			String output = invoker.invoke(failure.input());
			if (output == null || output.isBlank()) {
				unfixed.add(failure.input());
				continue;
			}
			String failed = failure.failedOutput();
			if (failed != null && !failed.isBlank() && output.startsWith(failed)) {
				unfixed.add(failure.input());
			}
		}
		return unfixed;
	}

	/**
	 * Deploys the pack and runs it against the eval tasks, returning its pass-rate.
	 * Exposed so the loop can do the "live re-eval &lt; baseline" regression check on a
	 * pack's current content.
	 * @param pack the pack to re-evaluate
	 * @return the pack's pass-rate against the eval tasks.
	 */
	public double reeval(AgentSpec pack) {
		return reeval(pack, null);
	}

	/**
	 * As {@link #reeval(AgentSpec)}, running the pack's steps through one named LLM.
	 * @param pack the pack to re-evaluate
	 * @param model the LLM the re-eval runs on, or empty for the configured default
	 * @return the pack's pass-rate against the eval tasks.
	 */
	public double reeval(AgentSpec pack, String model) {
		var invoker = this.invokerFactory.invokerFor(pack, model);
		List<String> outputs = new ArrayList<>();
		for (EvalTask task : this.evalTasks) {
			outputs.add(invoker.invoke(task.input()));
		}
		return EvalScorer.score(this.evalTasks, outputs);
	}

	/**
	 * A triggering production failure: the input that failed and the (possibly truncated)
	 * output excerpt the runtime recorded for it. The gate re-runs the candidate on the
	 * input and requires an output that is non-blank and does not merely reproduce
	 * {@code failedOutput}.
	 *
	 * @param input the input that failed
	 * @param failedOutput the (possibly truncated) output excerpt recorded for the
	 * failure
	 */
	public record FailedInput(String input, String failedOutput) {
	}

}
