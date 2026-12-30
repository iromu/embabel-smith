/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.skill;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.iromu.embabel.smith.builder.BuildObserver;
import org.iromu.embabel.smith.builder.BuildOptions;
import org.iromu.embabel.smith.builder.core.AgentSpecName;
import org.iromu.embabel.smith.builder.core.SpecPromptCaller;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleStamper;
import org.iromu.embabel.smith.builder.publish.CollisionException;
import org.iromu.embabel.smith.builder.publish.FolderPublisher;
import org.iromu.embabel.smith.builder.publish.GitPublisher;
import org.iromu.embabel.smith.builder.publish.PublishResult;
import org.iromu.embabel.smith.builder.publish.PublishTarget;
import org.iromu.embabel.smith.builder.publish.Publisher;
import org.iromu.embabel.smith.builder.publish.SkillPublishable;
import org.iromu.embabel.smith.builder.security.AgentSpecSecurityScanner;
import org.iromu.embabel.smith.builder.security.ScanReport;
import org.iromu.embabel.smith.builder.security.ScanVerdict;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;

public class SkillBuilderService {

	private final SpecPromptCaller caller;

	private final SkillGenerator generator;

	private final String evalsPrompt;

	private final EvalRunner runner;

	private final AgentSpecSecurityScanner scanner = new AgentSpecSecurityScanner();

	private final LifecycleStamper stamper = new LifecycleStamper();

	private final SkillInspector inspector = new SkillInspector();

	public SkillBuilderService(SpecPromptCaller caller) {
		this(caller, SkillPrompts.generateSkill(), SkillPrompts.generateEvals(), SkillPrompts.gradeEval(),
				SkillPrompts.agentWithSkill(), SkillPrompts.agentBaseline());
	}

	/**
	 * The wiring {@code BuildCommand} uses; a null host is an ordinary build.
	 * @param caller the builder's model layer.
	 * @param scriptHost the host to run the skill's scripts with, or null.
	 */
	public SkillBuilderService(SpecPromptCaller caller, SkillScriptHost scriptHost) {
		this(caller, SkillPrompts.generateSkill(), SkillPrompts.generateEvals(), SkillPrompts.gradeEval(),
				SkillPrompts.agentWithSkill(), SkillPrompts.agentBaseline(), scriptHost);
	}

	public SkillBuilderService(SpecPromptCaller caller, String skillPrompt, String evalsPrompt, String gradePrompt,
			String withSkillPrompt, String baselinePrompt) {
		this(caller, skillPrompt, evalsPrompt, gradePrompt, withSkillPrompt, baselinePrompt, null);
	}

	public SkillBuilderService(SpecPromptCaller caller, String skillPrompt, String evalsPrompt, String gradePrompt,
			String withSkillPrompt, String baselinePrompt, SkillScriptHost scriptHost) {
		this.caller = caller;
		this.generator = new SkillGenerator(caller, skillPrompt);
		this.evalsPrompt = evalsPrompt;
		this.runner = new EvalRunner(caller, new SkillGrader(caller, gradePrompt), withSkillPrompt, baselinePrompt,
				scriptHost);
	}

	/**
	 * Builds one skill per stage of a process specification, through the same
	 * {@link #build(String, PublishTarget, BuildOptions)} gates a hand-written
	 * description meets; this method adds none of its own.
	 * @param multiAgentSpec the decomposition to build skills from.
	 * @param target the destination each stage's skill publishes to.
	 * @param options the per-build knobs, applied to every stage alike.
	 * @return the first blocked stage, or the final stage's result when all of them
	 * built.
	 */
	public SkillBuildResult buildFromMultiAgentSpec(MultiAgentSpec multiAgentSpec, PublishTarget target,
			BuildOptions options) {
		List<AgentSpec> stages = multiAgentSpec.agents();
		if (stages.isEmpty()) {
			return SkillBuildResult.blocked("decompose", multiAgentSpec.process(),
					List.of("the process declares no stages, so there is no skill to build"), null, null);
		}
		SkillBuildResult result = null;
		for (AgentSpec stage : stages) {
			result = build(stageDescription(stage), target, options);
			if (!result.isBuilt()) {
				return result;
			}
		}
		return result;
	}

	/**
	 * The stage's description, assembled from the fields the spec already carries — no
	 * model call.
	 * @param stage the member agent to describe.
	 * @return the stage description.
	 */
	private static String stageDescription(AgentSpec stage) {
		StringBuilder description = new StringBuilder("Stage ").append(stage.name()).append(". ");
		for (ActionStepSpec step : stage.steps()) {
			description.append(step.name()).append(": ").append(step.description());
			if (!step.inputTypeNames().isEmpty()) {
				description.append(" (from ").append(String.join(", ", step.inputTypeNames())).append(')');
			}
			description.append(" produces ").append(step.outputTypeName()).append(". ");
		}
		return description.toString().trim();
	}

	/**
	 * Builds a skill from a description and publishes it when every gate passes.
	 * @param description the business-process description to compile.
	 * @param target the destination to publish to.
	 * @param options the per-build knobs; the skill gate reads
	 * {@link BuildOptions#minLift()}, and the inspection gate reads
	 * {@link BuildOptions#maxInspect()} and {@link BuildOptions#fullInspection()}.
	 * @return the build outcome, including the lift it was gated on.
	 */
	public SkillBuildResult build(String description, PublishTarget target, BuildOptions options) {
		return build(description, target, options, BuildObserver.NOOP);
	}

	public SkillBuildResult build(String description, PublishTarget target, BuildOptions options,
			BuildObserver observer) {
		// 1–3. Generate, frontmatter, inspect — redrafting while the inspection still
		// refuses,
		// with the loop's last round as an explicit break: the skill that leaves it is
		// the one
		// that was inspected, and no redraft is paid for after the verdict is known.
		String skillName = AgentSpecName.slug(description);
		int maxInspect = Math.max(0, options.maxInspect());
		Skill skill = null;
		SkillInspector.Inspection inspection = null;
		List<String> redraftFindings = List.of();
		int drafts = 0;
		observer.stage("generate", BuildObserver.StageState.STARTED, 0L);
		long generateStart = System.nanoTime();
		for (int round = 0; round <= maxInspect; round++) {
			drafts++;
			try {
				skill = this.generator.generate(skillName, description, redraftFindings);
			}
			catch (IllegalStateException ex) {
				observer.event("blocked", "the model's answer was unusable: " + ex.getMessage());
				observer.stage("generate", BuildObserver.StageState.DONE, BuildObserver.elapsedMillis(generateStart));
				return SkillBuildResult.blocked("generate", skillName, List.of(ex.getMessage()), null, null);
			}
			observer.event("draft", "skill '" + skillName + "' drafted — round " + (round + 1));

			// 2. Frontmatter gate: a redraft is not asked to fix one, because the record
			// itself is wrong rather than the writing.
			List<String> frontmatter = SkillMdValidator.validate(skill.name(), skill.description());
			if (!frontmatter.isEmpty()) {
				observer.event("blocked", "the draft's frontmatter failed: " + String.join("; ", frontmatter));
				observer.stage("generate", BuildObserver.StageState.DONE, BuildObserver.elapsedMillis(generateStart));
				return SkillBuildResult.blocked("validate", skillName, frontmatter, null, null);
			}

			// 3. Inspection gate, before any eval scenario is drafted: it costs no model
			// calls. Its blocking findings go back to the model, joined by any script the
			// body names to run but the draft did not emit — a promise the folder must
			// keep.
			inspection = this.inspector.inspect(skill, options.fullInspection());
			redraftFindings = concatFindings(inspection.blockingFindings(),
					SkillFileReferences.unkeptScriptPromises(skill));
			if (redraftFindings.isEmpty()) {
				break;
			}
			if (round == maxInspect) {
				observer.event("blocked", "the draft still refuses: " + String.join("; ", redraftFindings));
				observer.stage("generate", BuildObserver.StageState.DONE, BuildObserver.elapsedMillis(generateStart));
				return SkillBuildResult.blocked("inspect", skillName, redraftFindings, null, null,
						inspectionReport(inspection, drafts, options.fullInspection()));
			}
		}
		observer.stage("generate", BuildObserver.StageState.DONE, BuildObserver.elapsedMillis(generateStart));
		observer.event("draft", "skill '" + skillName + "' passed inspection after " + drafts + " draft(s)");
		SkillBuildResult.InspectionReport inspected = inspectionReport(inspection, drafts, options.fullInspection());

		// 4–6. Both arms, and the lift between them.
		EvalSuite evals;
		try {
			evals = BuildObserver.observed("evals", observer,
					() -> EvalSource.generate(this.caller, this.evalsPrompt, skillName, description));
		}
		catch (IllegalStateException ex) {
			observer.event("blocked", "the eval draft was unusable: " + ex.getMessage());
			return SkillBuildResult.blocked("eval", skillName, List.of(ex.getMessage()), null, null, inspected);
		}
		if (evals.evals().isEmpty()) {
			observer.event("blocked", "the model drafted no eval scenarios");
			return SkillBuildResult.blocked("eval", skillName,
					List.of("the model drafted no eval scenarios, so the skill cannot be validated"), null, null,
					inspected);
		}
		List<Integer> unmeasurable = evals.evals()
			.stream()
			.filter((eval) -> eval.expectations().isEmpty())
			.map(EvalSuite.Eval::id)
			.toList();
		if (!unmeasurable.isEmpty()) {
			observer.event("blocked", "eval scenarios with no expectations measure nothing");
			return SkillBuildResult.blocked("eval", skillName,
					List.of("the model drafted eval scenarios with no expectations (scenario "
							+ unmeasurable.stream().map(String::valueOf).collect(Collectors.joining(", "))
							+ "), so they measure nothing; every scenario must state at least one expectation"),
					null, null, inspected);
		}
		observer.event("eval", evals.evals().size() + " eval scenarios drafted");
		// The draft loop has settled the skill; the stage lambdas below see one value.
		Skill drafted = skill;
		Benchmark.Summary summary = BuildObserver.observed("benchmark", observer,
				() -> Benchmark.aggregate(this.runner.run(drafted, evals)));
		observer.event("eval", "benchmark: with-skill " + percent(summary.withPassRate()) + " vs no-skill "
				+ percent(summary.withoutPassRate()) + " — lift " + percent(summary.lift()));
		if (summary.lift() <= options.minLift()) {
			observer.event("blocked", "the skill's lift does not exceed the required minimum");
			return SkillBuildResult.blocked("eval", skillName, liftIssues(summary, options.minLift()), summary, null,
					inspected);
		}

		// 7. Security gate (static, offline) over the two model-authored documents and
		// any
		// scripts. A script is the one part of a published skill that executes, so it is
		// scanned as code, not as text alone.
		ScanReport scan = BuildObserver.observed("security", observer, () -> this.scanner.scanSkill(skillName,
				List.of(drafted.toSkillMd(), evals.toJson()), drafted.scriptSources()));
		observer.event("security", "scan " + scan.verdict() + " — " + scan.findings().size() + " findings");
		if (scan.verdict() == ScanVerdict.BLOCK) {
			observer.event("blocked", "the security scan blocks the skill");
			List<String> findings = scan.findings()
				.stream()
				.map((f) -> f.severity() + " " + f.category() + ": " + f.message() + " [" + f.evidence() + "]")
				.toList();
			return SkillBuildResult.blocked("security", skillName, findings, summary, scan, inspected);
		}

		// 7b. Reference gate, static like the scan and for the same reason: what it
		// refuses
		// is an artifact that cannot do what it says, and the reader's loader refuses the
		// whole skill silently. See SkillFileReferences.
		List<String> dangling = SkillFileReferences.missing(skill);
		if (!dangling.isEmpty()) {
			observer.event("blocked", "the SKILL.md names references the folder does not contain");
			return SkillBuildResult.blocked("references", skillName,
					List.of("the SKILL.md names " + String.join(", ", dangling)
							+ ", which the published folder does not contain; a reader's loader refuses the whole"
							+ " skill on a missing reference, so the skill would publish unreadable — either emit the"
							+ " script it names or stop pointing at it"),
					summary, scan, inspected);
		}

		// 8. Lifecycle stamp: the with-skill pass rate is the baseline the library later
		// compares against.
		LifecycleMetadata lifecycle = this.stamper.stamp(SkillContentHash.of(skill, evals), summary.withPassRate());

		// 9. Publish (collision gate; no push by default). A null target means the caller
		// asked for a build without publishing — the studio's /author page does this.
		if (target == null) {
			observer.event("publish", "no output source — the build stops before publishing");
			return SkillBuildResult.built(skillName, drafted, summary, scan, lifecycle, null, inspected);
		}
		// The publish stage carries a checked exception, so it keeps its own frames
		// rather than the observed() wrapper, whose work throws none.
		observer.stage("publish", BuildObserver.StageState.STARTED, 0L);
		long publishStart = System.nanoTime();
		try (Publisher publisher = publisherFor(target)) {
			PublishResult published = publisher.publish(new SkillPublishable(skill, evals, lifecycle),
					options.overwrite(), options.push());
			observer.event("publish", "published '" + skillName + "' to " + published.location());
			observer.stage("publish", BuildObserver.StageState.DONE, BuildObserver.elapsedMillis(publishStart));
			return SkillBuildResult.built(skillName, drafted, summary, scan, lifecycle, published, inspected);
		}
		catch (CollisionException ex) {
			observer.stage("publish", BuildObserver.StageState.FAILED, BuildObserver.elapsedMillis(publishStart));
			return SkillBuildResult.blocked("publish", skillName, List.of(ex.getMessage()), summary, scan, inspected);
		}
		catch (IOException ex) {
			observer.stage("publish", BuildObserver.StageState.FAILED, BuildObserver.elapsedMillis(publishStart));
			throw new IllegalStateException("Failed to publish skill '" + skillName + "': " + ex.getMessage(), ex);
		}
	}

	private static String percent(double value) {
		return String.format(Locale.ROOT, "%.3f", value);
	}

	/**
	 * What the gate did, in the form the build report carries. The checks it requested
	 * are quoted so a reader can see the lineup was the binary-free one.
	 * @param inspection the gate's verdict
	 * @param drafts the number of drafts the gate consumed
	 * @param fullInspection whether the operator asked for the binary-backed checks
	 * @return the report's inspection section
	 */
	private static SkillBuildResult.InspectionReport inspectionReport(SkillInspector.Inspection inspection, int drafts,
			boolean fullInspection) {
		return new SkillBuildResult.InspectionReport(SkillInspector.requestedChecks(fullInspection).size(),
				inspection.qualityScore(), drafts, inspection.advisoryFindings(), inspection.incompleteScans(),
				inspection.checksNotRun());
	}

	/**
	 * The inspection's blocking findings and the script promises the draft left unkept,
	 * as the one list the redraft loop resolves.
	 * @param inspectionFindings the inspection gate's blocking findings
	 * @param scriptPromises the findings for scripts the body names but the folder lacks
	 * @return the merged findings, either list alone when the other is empty
	 */
	private static List<String> concatFindings(List<String> inspectionFindings, List<String> scriptPromises) {
		if (scriptPromises.isEmpty()) {
			return inspectionFindings;
		}
		if (inspectionFindings.isEmpty()) {
			return scriptPromises;
		}
		var merged = new ArrayList<String>(inspectionFindings);
		merged.addAll(scriptPromises);
		return List.copyOf(merged);
	}

	/**
	 * Why the lift gate stopped the build: the margin required, and the scenarios that
	 * did not move.
	 * @param summary the benchmark summary.
	 * @param minLift the lift the gate required.
	 * @return the issues to report.
	 */
	private static List<String> liftIssues(Benchmark.Summary summary, double minLift) {
		List<String> issues = new ArrayList<>();
		issues.add("skill lift " + String.format("%+.3f", summary.lift()) + " does not exceed the required "
				+ String.format("%+.3f", minLift) + " (with-skill " + String.format("%.3f", summary.withPassRate())
				+ " vs no-skill baseline " + String.format("%.3f", summary.withoutPassRate()) + ")");
		for (Benchmark.EvalScore score : summary.perEval()) {
			if (score.withPassed() <= score.withoutPassed()) {
				issues
					.add("eval " + score.evalId() + " did not improve with the skill: with " + score.withPassed() + "/"
							+ score.withTotal() + " vs without " + score.withoutPassed() + "/" + score.withoutTotal());
			}
		}
		return issues;
	}

	private static Publisher publisherFor(PublishTarget target) {
		return switch (target.type()) {
			case FOLDER -> new FolderPublisher(target);
			case GIT -> new GitPublisher(target);
		};
	}

}
