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
import org.iromu.embabel.smith.builder.core.BuilderAgent;
import org.iromu.embabel.smith.builder.core.Candidate;
import org.iromu.embabel.smith.builder.core.CandidateShape;
import org.iromu.embabel.smith.builder.core.CompiledDraft;
import org.iromu.embabel.smith.builder.core.MultiAgentSpecGenerator;
import org.iromu.embabel.smith.builder.core.MultiAgentSpecRepair;
import org.iromu.embabel.smith.builder.core.Recommendation;
import org.iromu.embabel.smith.builder.core.ValidatedDraft;
import org.iromu.embabel.smith.builder.eval.AgentSpecInvoker;
import org.iromu.embabel.smith.builder.eval.EvalScorer;
import org.iromu.embabel.smith.builder.eval.EvalTask;
import org.iromu.embabel.smith.builder.eval.InvokerFactory;
import org.iromu.embabel.smith.builder.eval.MultiAgentSpecInvokerFactory;
import org.iromu.embabel.smith.builder.eval.PromptRewriter;
import org.iromu.embabel.smith.builder.eval.RefinementLoop;
import org.iromu.embabel.smith.builder.eval.RefinementOutcome;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleStamper;
import org.iromu.embabel.smith.builder.lifecycle.MultiAgentSpecContentHash;
import org.iromu.embabel.smith.builder.lifecycle.SpecContentHash;
import org.iromu.embabel.smith.builder.publish.AgentSpecPublishable;
import org.iromu.embabel.smith.builder.publish.CollisionException;
import org.iromu.embabel.smith.builder.publish.FolderPublisher;
import org.iromu.embabel.smith.builder.publish.GitPublisher;
import org.iromu.embabel.smith.builder.publish.MultiAgentSpecPublishable;
import org.iromu.embabel.smith.builder.publish.PublishResult;
import org.iromu.embabel.smith.builder.publish.PublishTarget;
import org.iromu.embabel.smith.builder.publish.Publishable;
import org.iromu.embabel.smith.builder.publish.Publisher;
import org.iromu.embabel.smith.builder.security.AgentSpecSecurityScanner;
import org.iromu.embabel.smith.builder.security.ScanReport;
import org.iromu.embabel.smith.builder.security.ScanVerdict;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.validation.AgentSpecValidator;
import org.iromu.embabel.smith.specformat.validation.MultiAgentSpecValidationResult;
import org.iromu.embabel.smith.specformat.validation.MultiAgentSpecValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BuilderService {

	private static final Logger log = LoggerFactory.getLogger(BuilderService.class);

	private final BuilderAgent builder;

	private final InvokerFactory invokerFactory;

	private final MultiAgentSpecInvokerFactory multiAgentSpecInvokerFactory;

	private final MultiAgentSpecGenerator multiAgentSpecGenerator;

	private final PromptRewriter rewriter;

	private final List<EvalTask> evalTasks;

	private final AgentSpecSecurityScanner scanner = new AgentSpecSecurityScanner();

	private final LifecycleStamper stamper = new LifecycleStamper();

	private final MultiAgentSpecValidator multiAgentSpecValidator = new MultiAgentSpecValidator();

	private final AgentSpecValidator specValidator = new AgentSpecValidator();

	public BuilderService(BuilderAgent builder, InvokerFactory invokerFactory, PromptRewriter rewriter,
			List<EvalTask> evalTasks) {
		this(builder, invokerFactory, null, null, rewriter, evalTasks);
	}

	public BuilderService(BuilderAgent builder, InvokerFactory invokerFactory,
			MultiAgentSpecInvokerFactory multiAgentSpecInvokerFactory, MultiAgentSpecGenerator multiAgentSpecGenerator,
			PromptRewriter rewriter, List<EvalTask> evalTasks) {
		this.builder = builder;
		this.invokerFactory = invokerFactory;
		this.multiAgentSpecInvokerFactory = multiAgentSpecInvokerFactory;
		this.multiAgentSpecGenerator = multiAgentSpecGenerator;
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
			return BuildResult.blocked("build", compiled.spec().name(), compiled.issues(), null, null, compiled.spec());
		}
		observer.event("draft", draftShape(compiled.spec()));
		ValidatedDraft validated = BuildObserver.observed("validate", observer,
				() -> this.builder.validateDraft(compiled));
		if (!validated.valid()) {
			validated.issues()
				.forEach((issue) -> log.warn("draft '{}' failed validation: {}", validated.spec().name(), issue));
			observer.event("blocked", "the draft failed validation: " + String.join("; ", validated.issues()));
			return BuildResult.blocked("build", validated.spec().name(), validated.issues(), null, null,
					validated.spec());
		}
		BuildObserver.observed("write-spec", observer, () -> {
			this.builder.writeAgentSpec(validated);
			return null;
		});
		AgentSpec spec = validated.spec();

		MultiAgentSpecCandidate multiAgentSpec = generateMultiAgentSpecCandidate(description, options, observer);

		RefinementOutcome outcome = BuildObserver.observed("evaluate", observer, () -> refine(spec, options, observer));
		Candidate single = Candidate.singleAgent(spec.name(), outcome.score());
		Candidate multi = BuildObserver.observed("score", observer,
				() -> scoreMultiAgentSpec(multiAgentSpec, options.model(), observer));
		Recommendation recommendation = Recommendation.choose(single, multi,
				(multiAgentSpec != null && !multiAgentSpec.valid()) ? multiAgentSpec.note() : null);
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
		if (multiAgentSpec != null && multiAgentSpec.valid()) {
			this.builder.writeMultiAgentSpec(multiAgentSpec.spec());
		}

		ScanReport scan = BuildObserver.observed("security", observer,
				() -> scan(recommendation, spec, multiAgentSpec));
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
						? this.stamper.stamp(MultiAgentSpecContentHash.of(multiAgentSpec.spec()), score)
						: this.stamper.stamp(SpecContentHash.of(spec), score));

		Publishable unit = (recommendation.shape() == CandidateShape.MULTI_AGENT)
				? new MultiAgentSpecPublishable(multiAgentSpec.spec(), lifecycle)
				: new AgentSpecPublishable(spec, lifecycle);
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
		BuildResult both = result.withBuiltSpec(spec);
		return (multiAgentSpec != null && multiAgentSpec.valid()) ? both.withBuiltMultiAgentSpec(multiAgentSpec.spec())
				: both;
	}

	// The draft's shape as the observability names it: the agent, the goal it exports,
	// the
	// steps that carry it, and the tool groups they reach for.
	private static String draftShape(AgentSpec spec) {
		StringBuilder shape = new StringBuilder("draft '").append(spec.name()).append('\'');
		if (spec.goal() != null) {
			shape.append(": goal '").append(spec.goal().name()).append("' → ").append(spec.goal().outputTypeName());
		}
		shape.append("; steps: ")
			.append(spec.steps().stream().map(ActionStepSpec::name).collect(Collectors.joining(", ")));
		String tools = spec.steps()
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
	private MultiAgentSpecCandidate generateMultiAgentSpecCandidate(String description, BuildOptions options,
			BuildObserver observer) {
		if (this.multiAgentSpecGenerator == null) {
			return null;
		}
		MultiAgentSpecCandidate generated = BuildObserver.observed("generate-process", observer,
				() -> generateMultiAgentSpec(description, options.model()));
		if (generated.spec() != null) {
			observer.event("process", "process '" + generated.spec().process() + "': agents "
					+ generated.spec().agents().stream().map(AgentSpec::name).collect(Collectors.joining(", ")));
		}
		else if (generated.note() != null) {
			observer.event("process", "the multi-agent candidate failed: " + generated.note());
		}
		return generated;
	}

	private RefinementOutcome refine(AgentSpec spec, BuildOptions options, BuildObserver observer) {
		return new RefinementLoop(this.invokerFactory, this.rewriter, this.evalTasks, options.scoreGate(),
				options.maxRefine(), options.model(), observer)
			.refine(spec);
	}

	private MultiAgentSpecCandidate generateMultiAgentSpec(String description, String model) {
		if (this.multiAgentSpecGenerator == null) {
			return null;
		}
		MultiAgentSpec multiAgentSpec;
		try {
			multiAgentSpec = this.multiAgentSpecGenerator.generateMultiAgentSpec(description, model).process();
		}
		catch (IllegalStateException ex) {
			log.warn("the multi-agent candidate failed to generate: {}", ex.getMessage(), ex);
			return new MultiAgentSpecCandidate(null, null,
					"the multi-agent candidate failed to generate: " + ex.getMessage());
		}
		MultiAgentSpecValidationResult validation = this.multiAgentSpecValidator.validate(multiAgentSpec);
		if (validation.hasCycle()) {
			MultiAgentSpecRepair.Result repaired = MultiAgentSpecRepair.repair(multiAgentSpec, validation);
			multiAgentSpec = repaired.multiAgentSpec();
			validation = repaired.validation();
		}
		// A process is only as publishable as its specs: each one has to pass the same
		// structural validation a lone spec is held to, or the runtime would refuse to
		// ingest the process the build just published.
		List<String> issues = new ArrayList<>(validation.issues());
		for (AgentSpec spec : multiAgentSpec.agents()) {
			this.specValidator.validate(spec)
				.issues()
				.forEach(
						(issue) -> issues.add("spec '" + spec.name() + "': " + issue.code() + " — " + issue.message()));
		}
		for (String issue : issues) {
			log.warn("multi-agent candidate '{}' failed validation: {}", multiAgentSpec.process(), issue);
		}
		MultiAgentSpecValidationResult merged = new MultiAgentSpecValidationResult(issues, validation.sharedTypes(),
				validation.connected(), validation.cycle());
		String note = merged.isValid() ? null : String.join("; ", issues);
		return new MultiAgentSpecCandidate(multiAgentSpec, merged, note);
	}

	private Candidate scoreMultiAgentSpec(MultiAgentSpecCandidate multiAgentSpec, String model,
			BuildObserver observer) {
		if (multiAgentSpec == null || multiAgentSpec.spec() == null) {
			return null;
		}
		String name = multiAgentSpec.spec().process();
		if (!multiAgentSpec.valid()) {
			return Candidate.multiAgent(name, false, null);
		}
		AgentSpecInvoker invoker = this.multiAgentSpecInvokerFactory.invokerFor(multiAgentSpec.spec(), model, observer);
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
		if (recommendation.multiAgentSpecNote() != null) {
			issues.add(recommendation.multiAgentSpecNote());
		}
		return issues;
	}

	private ScanReport scan(Recommendation recommendation, AgentSpec spec, MultiAgentSpecCandidate multiAgentSpec) {
		if (recommendation.shape() == CandidateShape.MULTI_AGENT) {
			return this.scanner.scanProcess(recommendation.chosen().name(), multiAgentSpec.spec().agents());
		}
		return this.scanner.scan(spec);
	}

	private static Publisher publisherFor(PublishTarget target) {
		return switch (target.type()) {
			case FOLDER -> new FolderPublisher(target);
			case GIT -> new GitPublisher(target);
		};
	}

	private record MultiAgentSpecCandidate(MultiAgentSpec spec, MultiAgentSpecValidationResult validation,
			String note) {

		boolean valid() {
			return this.spec != null && this.validation != null && this.validation.isValid();
		}

	}

}
