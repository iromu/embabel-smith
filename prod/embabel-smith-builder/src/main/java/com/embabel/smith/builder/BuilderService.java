/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.builder;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.embabel.agent.domain.io.UserInput;
import com.embabel.smith.builder.core.AgentsPackGenerator;
import com.embabel.smith.builder.core.AgentsPackRepair;
import com.embabel.smith.builder.core.BuilderAgent;
import com.embabel.smith.builder.core.Candidate;
import com.embabel.smith.builder.core.CandidateShape;
import com.embabel.smith.builder.core.CompiledDraft;
import com.embabel.smith.builder.core.Recommendation;
import com.embabel.smith.builder.core.ValidatedDraft;
import com.embabel.smith.builder.eval.AgentSpecInvoker;
import com.embabel.smith.builder.eval.AgentsPackInvokerFactory;
import com.embabel.smith.builder.eval.EvalScorer;
import com.embabel.smith.builder.eval.EvalTask;
import com.embabel.smith.builder.eval.InvokerFactory;
import com.embabel.smith.builder.eval.PromptRewriter;
import com.embabel.smith.builder.eval.RefinementLoop;
import com.embabel.smith.builder.eval.RefinementOutcome;
import com.embabel.smith.builder.lifecycle.AgentsPackContentHash;
import com.embabel.smith.builder.lifecycle.LifecycleMetadata;
import com.embabel.smith.builder.lifecycle.LifecycleStamper;
import com.embabel.smith.builder.lifecycle.SpecContentHash;
import com.embabel.smith.builder.publish.AgentSpecPublishable;
import com.embabel.smith.builder.publish.AgentsPackPublishable;
import com.embabel.smith.builder.publish.CollisionException;
import com.embabel.smith.builder.publish.FolderPublisher;
import com.embabel.smith.builder.publish.GitPublisher;
import com.embabel.smith.builder.publish.PublishResult;
import com.embabel.smith.builder.publish.PublishTarget;
import com.embabel.smith.builder.publish.Publishable;
import com.embabel.smith.builder.publish.Publisher;
import com.embabel.smith.builder.security.AgentSpecSecurityScanner;
import com.embabel.smith.builder.security.ScanReport;
import com.embabel.smith.builder.security.ScanVerdict;
import com.embabel.smith.common.model.AgentSpec;
import com.embabel.smith.common.model.AgentsPack;
import com.embabel.smith.common.validation.AgentSpecValidator;
import com.embabel.smith.common.validation.AgentsPackValidationResult;
import com.embabel.smith.common.validation.AgentsPackValidator;

/**
 * The product builder: a thin, plain-class orchestration the studio reuses. One
 * description, two candidates — a single-agent spec and an agents-pack — scored against
 * the same eval tasks, with the winner published and both kept on disk.
 *
 * <p>
 * Each gate stops the build and reports the stage and reason; nothing is published when a
 * gate fails. Rationale: docs/architecture/builder.md.
 *
 * @author Ivan Rodriguez
 */
public class BuilderService {

	private final BuilderAgent builder;

	private final InvokerFactory invokerFactory;

	private final AgentsPackInvokerFactory agentsPackInvokerFactory;

	private final AgentsPackGenerator agentsPackGenerator;

	private final PromptRewriter rewriter;

	private final List<EvalTask> evalTasks;

	private final AgentSpecSecurityScanner scanner = new AgentSpecSecurityScanner();

	private final LifecycleStamper stamper = new LifecycleStamper();

	private final AgentsPackValidator agentsPackValidator = new AgentsPackValidator();

	private final AgentSpecValidator packValidator = new AgentSpecValidator();

	/**
	 * A build with one candidate: no process generator, so the single-agent spec is the
	 * only thing on offer.
	 * @param builder the build component that compiles, validates and writes the pack
	 * @param invokerFactory the factory that deploys a pack for eval
	 * @param rewriter the prompt rewriter the refinement loop drives
	 * @param evalTasks the eval tasks both candidates are scored against
	 */
	public BuilderService(BuilderAgent builder, InvokerFactory invokerFactory, PromptRewriter rewriter,
			List<EvalTask> evalTasks) {
		this(builder, invokerFactory, null, null, rewriter, evalTasks);
	}

	/**
	 * A build with both candidates.
	 * @param builder the build component that compiles, validates and writes the pack
	 * @param invokerFactory the factory that deploys a pack for eval
	 * @param agentsPackInvokerFactory the factory that deploys every pack of an
	 * agents-pack for eval
	 * @param agentsPackGenerator the generator of the multi-agent candidate
	 * @param rewriter the prompt rewriter the refinement loop drives
	 * @param evalTasks the eval tasks both candidates are scored against
	 */
	public BuilderService(BuilderAgent builder, InvokerFactory invokerFactory,
			AgentsPackInvokerFactory agentsPackInvokerFactory, AgentsPackGenerator agentsPackGenerator,
			PromptRewriter rewriter, List<EvalTask> evalTasks) {
		this.builder = builder;
		this.invokerFactory = invokerFactory;
		this.agentsPackInvokerFactory = agentsPackInvokerFactory;
		this.agentsPackGenerator = agentsPackGenerator;
		this.rewriter = rewriter;
		this.evalTasks = (evalTasks != null) ? List.copyOf(evalTasks) : List.of();
	}

	public BuildResult build(String description, PublishTarget target, BuildOptions options) {
		CompiledDraft compiled = this.builder.compileFromDescription(new UserInput(description), options.technique(),
				options.model());
		if (compiled.hasIssues()) {
			// Issues here mean the description was ambiguous or unsupported, not that the
			// draft
			// failed validation.
			return BuildResult.blocked("build", compiled.pack().name(), compiled.issues(), null, null, compiled.pack());
		}
		ValidatedDraft validated = this.builder.validateDraft(compiled);
		if (!validated.valid()) {
			return BuildResult.blocked("build", validated.pack().name(), validated.issues(), null, null,
					validated.pack());
		}
		this.builder.writeAgentSpec(validated);
		AgentSpec pack = validated.pack();

		AgentsPackCandidate agentsPack = generateAgentsPack(description, options.model());

		RefinementOutcome outcome = refine(pack, options);
		Candidate single = Candidate.singleAgent(pack.name(), outcome.score());
		Candidate multi = scoreAgentsPack(agentsPack, options.model());
		Recommendation recommendation = Recommendation.choose(single, multi,
				(agentsPack != null && !agentsPack.valid()) ? agentsPack.note() : null);

		// The gate is on the candidate the build recommends, not on both.
		double score = recommendation.score();
		if (score < options.scoreGate()) {
			return BuildResult.blocked("eval", recommendation.chosen().name(),
					gateIssues(recommendation, outcome, options), score, null, null);
		}

		// The spec was written above; the process lands beside it.
		if (agentsPack != null && agentsPack.valid()) {
			this.builder.writeAgentsPack(agentsPack.spec());
		}

		ScanReport scan = scan(recommendation, pack, agentsPack);
		if (scan.verdict() == ScanVerdict.BLOCK) {
			List<String> findings = scan.findings()
				.stream()
				.map((f) -> f.severity() + " " + f.category() + ": " + f.message() + " [" + f.evidence() + "]")
				.toList();
			return BuildResult.blocked("security", recommendation.chosen().name(), findings, score, scan, null);
		}

		LifecycleMetadata lifecycle = (recommendation.shape() == CandidateShape.MULTI_AGENT)
				? this.stamper.stamp(AgentsPackContentHash.of(agentsPack.spec()), score)
				: this.stamper.stamp(SpecContentHash.of(pack), score);

		Publishable unit = (recommendation.shape() == CandidateShape.MULTI_AGENT)
				? new AgentsPackPublishable(agentsPack.spec(), lifecycle) : new AgentSpecPublishable(pack, lifecycle);
		try (Publisher publisher = publisherFor(target)) {
			PublishResult published = publisher.publish(unit, options.overwrite(), options.push());
			return BuildResult.built(unit.name(), score, scan, lifecycle, published, recommendation);
		}
		catch (CollisionException ex) {
			return BuildResult.blocked("publish", unit.name(), List.of(ex.getMessage()), score, scan, null);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Failed to publish '" + unit.name() + "': " + ex.getMessage(), ex);
		}
	}

	/**
	 * The pack's eval, with the bounded prompt refinement the score gate asks for.
	 * @param pack the pack to run
	 * @param options the per-build knobs
	 * @return the outcome of the eval/refine loop
	 */
	private RefinementOutcome refine(AgentSpec pack, BuildOptions options) {
		return new RefinementLoop(this.invokerFactory, this.rewriter, this.evalTasks, options.scoreGate(),
				options.maxRefine(), options.model())
			.refine(pack);
	}

	/**
	 * The second candidate. A candidate that cannot be generated or repaired is reported
	 * rather than guessed at — the single-agent candidate stands on its own.
	 * @param description the business-process description to decompose
	 * @param model the LLM to decompose with, or empty for the configured default
	 * @return the candidate, or {@code null} when this build has no process generator or
	 * the model produced no process
	 */
	private AgentsPackCandidate generateAgentsPack(String description, String model) {
		if (this.agentsPackGenerator == null) {
			return null;
		}
		AgentsPack agentsPack;
		try {
			agentsPack = this.agentsPackGenerator.generateAgentsPack(description, model).process();
		}
		catch (IllegalStateException ex) {
			return new AgentsPackCandidate(null, null,
					"the multi-agent candidate failed to generate: " + ex.getMessage());
		}
		AgentsPackValidationResult validation = this.agentsPackValidator.validate(agentsPack);
		if (validation.hasCycle()) {
			AgentsPackRepair.Result repaired = AgentsPackRepair.repair(agentsPack, validation);
			agentsPack = repaired.agentsPack();
			validation = repaired.validation();
		}
		// A process is only as publishable as its packs: each one has to pass the same
		// structural validation a lone pack is held to, or the runtime would refuse to
		// ingest the process the build just published.
		List<String> issues = new ArrayList<>(validation.issues());
		for (AgentSpec pack : agentsPack.agents()) {
			this.packValidator.validate(pack)
				.issues()
				.forEach(
						(issue) -> issues.add("pack '" + pack.name() + "': " + issue.code() + " — " + issue.message()));
		}
		AgentsPackValidationResult merged = new AgentsPackValidationResult(issues, validation.sharedTypes(),
				validation.connected(), validation.cycle());
		String note = merged.isValid() ? null : String.join("; ", issues);
		return new AgentsPackCandidate(agentsPack, merged, note);
	}

	/**
	 * The multi-agent candidate scored the same way the pack is: every pack deployed into
	 * one scope and the process's entry goal run against each eval task. A process that
	 * did not validate is not worth a model call.
	 * @param agentsPack the agents-pack candidate, or {@code null}
	 * @param model the LLM the process's steps run on, or empty for the configured
	 * default
	 * @return the candidate, or {@code null} when there was none
	 */
	private Candidate scoreAgentsPack(AgentsPackCandidate agentsPack, String model) {
		if (agentsPack == null || agentsPack.spec() == null) {
			return null;
		}
		String name = agentsPack.spec().process();
		if (!agentsPack.valid()) {
			return Candidate.multiAgent(name, false, null);
		}
		AgentSpecInvoker invoker = this.agentsPackInvokerFactory.invokerFor(agentsPack.spec(), model);
		List<String> outputs = new ArrayList<>();
		for (EvalTask task : this.evalTasks) {
			outputs.add(invoker.invoke(task.input()));
		}
		return Candidate.multiAgent(name, true, EvalScorer.score(this.evalTasks, outputs));
	}

	/**
	 * Why the build stopped below its gate: the score that fell short, the failing tasks,
	 * and what became of the candidate that did not win.
	 * @param recommendation the recommendation that was gated
	 * @param outcome the single-agent candidate's eval outcome
	 * @param options the per-build knobs
	 * @return the issues to report
	 */
	private static List<String> gateIssues(Recommendation recommendation, RefinementOutcome outcome,
			BuildOptions options) {
		List<String> issues = new ArrayList<>();
		issues.add("eval score " + String.format("%.3f", recommendation.score()) + " is below the gate "
				+ options.scoreGate() + " for the recommended " + recommendation.chosen().shape().label()
				+ "; failing tasks: " + outcome.failingTasks());
		if (recommendation.agentsPackNote() != null) {
			issues.add(recommendation.agentsPackNote());
		}
		return issues;
	}

	/**
	 * The static scan over the packs the build publishes: the winning candidate's,
	 * whatever its shape — a process contributes every one of its packs.
	 * @param recommendation the recommendation the build settled on
	 * @param pack the single-agent candidate
	 * @param agentsPack the agents-pack candidate, or {@code null}
	 * @return the merged scan report
	 */
	private ScanReport scan(Recommendation recommendation, AgentSpec pack, AgentsPackCandidate agentsPack) {
		if (recommendation.shape() == CandidateShape.MULTI_AGENT) {
			return this.scanner.scanProcess(recommendation.chosen().name(), agentsPack.spec().agents());
		}
		return this.scanner.scan(pack);
	}

	private static Publisher publisherFor(PublishTarget target) {
		return switch (target.type()) {
			case FOLDER -> new FolderPublisher(target);
			case GIT -> new GitPublisher(target);
		};
	}

	/**
	 * The multi-agent candidate between generation and publication.
	 *
	 * @param spec the process, or {@code null} when it could not be generated
	 * @param validation its validation after any repair, or {@code null}
	 * @param note why the candidate is unusable, when it is
	 */
	private record AgentsPackCandidate(AgentsPack spec, AgentsPackValidationResult validation, String note) {

		boolean valid() {
			return this.spec != null && this.validation != null && this.validation.isValid();
		}

	}

}
