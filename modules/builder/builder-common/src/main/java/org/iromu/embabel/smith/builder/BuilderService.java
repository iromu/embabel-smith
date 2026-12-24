/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import com.embabel.agent.domain.io.UserInput;
import org.iromu.embabel.smith.builder.core.AgentsPackGenerator;
import org.iromu.embabel.smith.builder.core.AgentsPackRepair;
import org.iromu.embabel.smith.builder.core.BuilderAgent;
import org.iromu.embabel.smith.builder.core.Candidate;
import org.iromu.embabel.smith.builder.core.CandidateShape;
import org.iromu.embabel.smith.builder.core.CompiledDraft;
import org.iromu.embabel.smith.builder.core.Recommendation;
import org.iromu.embabel.smith.builder.core.ValidatedDraft;
import org.iromu.embabel.smith.builder.eval.AgentSpecInvoker;
import org.iromu.embabel.smith.builder.eval.AgentsPackInvokerFactory;
import org.iromu.embabel.smith.builder.eval.EvalScorer;
import org.iromu.embabel.smith.builder.eval.EvalTask;
import org.iromu.embabel.smith.builder.eval.InvokerFactory;
import org.iromu.embabel.smith.builder.eval.PromptRewriter;
import org.iromu.embabel.smith.builder.eval.RefinementLoop;
import org.iromu.embabel.smith.builder.eval.RefinementOutcome;
import org.iromu.embabel.smith.builder.lifecycle.AgentsPackContentHash;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleStamper;
import org.iromu.embabel.smith.builder.lifecycle.SpecContentHash;
import org.iromu.embabel.smith.builder.publish.AgentSpecPublishable;
import org.iromu.embabel.smith.builder.publish.AgentsPackPublishable;
import org.iromu.embabel.smith.builder.publish.CollisionException;
import org.iromu.embabel.smith.builder.publish.FolderPublisher;
import org.iromu.embabel.smith.builder.publish.GitPublisher;
import org.iromu.embabel.smith.builder.publish.PublishResult;
import org.iromu.embabel.smith.builder.publish.PublishTarget;
import org.iromu.embabel.smith.builder.publish.Publishable;
import org.iromu.embabel.smith.builder.publish.Publisher;
import org.iromu.embabel.smith.builder.security.AgentSpecSecurityScanner;
import org.iromu.embabel.smith.builder.security.ScanReport;
import org.iromu.embabel.smith.builder.security.ScanVerdict;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentsPack;
import org.iromu.embabel.smith.specformat.validation.AgentSpecValidator;
import org.iromu.embabel.smith.specformat.validation.AgentsPackValidationResult;
import org.iromu.embabel.smith.specformat.validation.AgentsPackValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BuilderService {

	private static final Logger log = LoggerFactory.getLogger(BuilderService.class);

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

	public BuilderService(BuilderAgent builder, InvokerFactory invokerFactory, PromptRewriter rewriter,
			List<EvalTask> evalTasks) {
		this(builder, invokerFactory, null, null, rewriter, evalTasks);
	}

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
		return build(description, target, options, BuildObserver.NOOP);
	}

	public BuildResult build(String description, PublishTarget target, BuildOptions options, BuildObserver observer) {
		CompiledDraft compiled = BuildObserver.observed("compile", observer, () -> this.builder
			.compileFromDescription(new UserInput(description), options.technique(), options.model()));
		if (compiled.hasIssues()) {
			// Issues here mean the description was ambiguous or unsupported, not that the
			// draft failed validation.
			observer.event("blocked", "the description produced issues: " + String.join("; ", compiled.issues()));
			return BuildResult.blocked("build", compiled.pack().name(), compiled.issues(), null, null, compiled.pack());
		}
		observer.event("draft", draftShape(compiled.pack()));
		ValidatedDraft validated = BuildObserver.observed("validate", observer,
				() -> this.builder.validateDraft(compiled));
		if (!validated.valid()) {
			validated.issues()
				.forEach((issue) -> log.warn("draft '{}' failed validation: {}", validated.pack().name(), issue));
			observer.event("blocked", "the draft failed validation: " + String.join("; ", validated.issues()));
			return BuildResult.blocked("build", validated.pack().name(), validated.issues(), null, null,
					validated.pack());
		}
		BuildObserver.observed("write-spec", observer, () -> {
			this.builder.writeAgentSpec(validated);
			return null;
		});
		AgentSpec pack = validated.pack();

		AgentsPackCandidate agentsPack = generateAgentsPackCandidate(description, options, observer);

		RefinementOutcome outcome = BuildObserver.observed("evaluate", observer, () -> refine(pack, options, observer));
		Candidate single = Candidate.singleAgent(pack.name(), outcome.score());
		Candidate multi = BuildObserver.observed("score", observer,
				() -> scoreAgentsPack(agentsPack, options.model(), observer));
		Recommendation recommendation = Recommendation.choose(single, multi,
				(agentsPack != null && !agentsPack.valid()) ? agentsPack.note() : null);
		observer.event("score",
				"recommending " + recommendation.chosen().shape().label() + " '" + recommendation.chosen().name()
						+ "' — eval score " + recommendation.score() + ", gate " + options.scoreGate());

		// The gate is on the candidate the build recommends, not on both.
		double score = recommendation.score();
		if (score < options.scoreGate()) {
			observer.event("blocked", "the recommended candidate is below the eval gate");
			return BuildResult.blocked("eval", recommendation.chosen().name(),
					gateIssues(recommendation, outcome, options), score, null, null);
		}

		// The spec was written above; the process lands beside it.
		if (agentsPack != null && agentsPack.valid()) {
			this.builder.writeAgentsPack(agentsPack.spec());
		}

		ScanReport scan = BuildObserver.observed("security", observer, () -> scan(recommendation, pack, agentsPack));
		observer.event("security", "scan " + scan.verdict() + " — " + scan.findings().size() + " findings");
		if (scan.verdict() == ScanVerdict.BLOCK) {
			List<String> findings = scan.findings()
				.stream()
				.map((f) -> f.severity() + " " + f.category() + ": " + f.message() + " [" + f.evidence() + "]")
				.toList();
			return BuildResult.blocked("security", recommendation.chosen().name(), findings, score, scan, null);
		}

		LifecycleMetadata lifecycle = BuildObserver.observed("stamp", observer,
				() -> (recommendation.shape() == CandidateShape.MULTI_AGENT)
						? this.stamper.stamp(AgentsPackContentHash.of(agentsPack.spec()), score)
						: this.stamper.stamp(SpecContentHash.of(pack), score));

		Publishable unit = (recommendation.shape() == CandidateShape.MULTI_AGENT)
				? new AgentsPackPublishable(agentsPack.spec(), lifecycle) : new AgentSpecPublishable(pack, lifecycle);
		BuildResult result;
		if (target == null) {
			observer.event("publish", "no output source — the build stops before publishing");
			result = BuildResult.built(unit.name(), score, scan, lifecycle, null, recommendation);
		}
		else {
			// The publish stage carries a checked exception, so it keeps its own frames
			// rather than the observed() wrapper, whose work throws none.
			observer.stage("publish", BuildObserver.StageState.STARTED, 0L);
			long publishStart = System.nanoTime();
			try (Publisher publisher = publisherFor(target)) {
				PublishResult published = publisher.publish(unit, options.overwrite(), options.push());
				observer.event("publish", "published '" + unit.name() + "' to " + published.location());
				observer.stage("publish", BuildObserver.StageState.DONE, BuildObserver.elapsedMillis(publishStart));
				result = BuildResult.built(unit.name(), score, scan, lifecycle, published, recommendation);
			}
			catch (CollisionException ex) {
				observer.stage("publish", BuildObserver.StageState.FAILED, BuildObserver.elapsedMillis(publishStart));
				return BuildResult.blocked("publish", unit.name(), List.of(ex.getMessage()), score, scan, null);
			}
			catch (IOException ex) {
				observer.stage("publish", BuildObserver.StageState.FAILED, BuildObserver.elapsedMillis(publishStart));
				throw new IllegalStateException("Failed to publish '" + unit.name() + "': " + ex.getMessage(), ex);
			}
		}
		// Both built units ride the result: the recommendation names which the build
		// chose, but the caller may pick either.
		BuildResult both = result.withBuiltSpec(pack);
		return (agentsPack != null && agentsPack.valid()) ? both.withBuiltAgentsPack(agentsPack.spec()) : both;
	}

	// The draft's shape as the observability names it: the agent, the goal it exports,
	// the
	// steps that carry it, and the tool groups they reach for.
	private static String draftShape(AgentSpec pack) {
		StringBuilder shape = new StringBuilder("draft '").append(pack.name()).append('\'');
		if (pack.goal() != null) {
			shape.append(": goal '").append(pack.goal().name()).append("' → ").append(pack.goal().outputTypeName());
		}
		shape.append("; steps: ")
			.append(pack.steps().stream().map(ActionStepSpec::name).collect(Collectors.joining(", ")));
		String tools = pack.steps()
			.stream()
			.flatMap((s) -> s.toolGroups().stream())
			.distinct()
			.collect(Collectors.joining(", "));
		if (!tools.isBlank()) {
			shape.append("; tool groups: ").append(tools);
		}
		return shape.toString();
	}

	// The multi-agent candidate, or null when the build has no generator for one.
	private AgentsPackCandidate generateAgentsPackCandidate(String description, BuildOptions options,
			BuildObserver observer) {
		if (this.agentsPackGenerator == null) {
			return null;
		}
		AgentsPackCandidate generated = BuildObserver.observed("generate-process", observer,
				() -> generateAgentsPack(description, options.model()));
		if (generated.spec() != null) {
			observer.event("process", "process '" + generated.spec().process() + "': agents "
					+ generated.spec().agents().stream().map(AgentSpec::name).collect(Collectors.joining(", ")));
		}
		else if (generated.note() != null) {
			observer.event("process", "the multi-agent candidate failed: " + generated.note());
		}
		return generated;
	}

	private RefinementOutcome refine(AgentSpec pack, BuildOptions options, BuildObserver observer) {
		return new RefinementLoop(this.invokerFactory, this.rewriter, this.evalTasks, options.scoreGate(),
				options.maxRefine(), options.model(), observer)
			.refine(pack);
	}

	private AgentsPackCandidate generateAgentsPack(String description, String model) {
		if (this.agentsPackGenerator == null) {
			return null;
		}
		AgentsPack agentsPack;
		try {
			agentsPack = this.agentsPackGenerator.generateAgentsPack(description, model).process();
		}
		catch (IllegalStateException ex) {
			log.warn("the multi-agent candidate failed to generate: {}", ex.getMessage(), ex);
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
		for (String issue : issues) {
			log.warn("multi-agent candidate '{}' failed validation: {}", agentsPack.process(), issue);
		}
		AgentsPackValidationResult merged = new AgentsPackValidationResult(issues, validation.sharedTypes(),
				validation.connected(), validation.cycle());
		String note = merged.isValid() ? null : String.join("; ", issues);
		return new AgentsPackCandidate(agentsPack, merged, note);
	}

	private Candidate scoreAgentsPack(AgentsPackCandidate agentsPack, String model, BuildObserver observer) {
		if (agentsPack == null || agentsPack.spec() == null) {
			return null;
		}
		String name = agentsPack.spec().process();
		if (!agentsPack.valid()) {
			return Candidate.multiAgent(name, false, null);
		}
		AgentSpecInvoker invoker = this.agentsPackInvokerFactory.invokerFor(agentsPack.spec(), model, observer);
		List<String> outputs = new ArrayList<>();
		for (EvalTask task : this.evalTasks) {
			observer.event("eval", "scoring the process against eval task '" + task.name() + "'");
			outputs.add(invoker.invoke(task.input()));
		}
		return Candidate.multiAgent(name, true, EvalScorer.score(this.evalTasks, outputs));
	}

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

	private record AgentsPackCandidate(AgentsPack spec, AgentsPackValidationResult validation, String note) {

		boolean valid() {
			return this.spec != null && this.validation != null && this.validation.isValid();
		}

	}

}
