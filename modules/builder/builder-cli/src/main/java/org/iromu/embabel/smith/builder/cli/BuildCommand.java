/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

import com.embabel.agent.api.common.Ai;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import org.iromu.embabel.smith.builder.BuildFlow;
import org.iromu.embabel.smith.builder.BuildOptions;
import org.iromu.embabel.smith.builder.BuildResult;
import org.iromu.embabel.smith.builder.BuilderService;
import org.iromu.embabel.smith.builder.blueprint.BlueprintLoader;
import org.iromu.embabel.smith.builder.blueprint.ProcessExtractor;
import org.iromu.embabel.smith.builder.core.AgentSpecGenerator;
import org.iromu.embabel.smith.builder.core.AgentSpecGenerators;
import org.iromu.embabel.smith.builder.core.AiSpecPromptCaller;
import org.iromu.embabel.smith.builder.core.BuildTarget;
import org.iromu.embabel.smith.builder.core.BuilderAgent;
import org.iromu.embabel.smith.builder.core.GenerationTechnique;
import org.iromu.embabel.smith.builder.core.SingleShotMultiAgentSpecGenerator;
import org.iromu.embabel.smith.builder.eval.AgentSpecInvokerFactory;
import org.iromu.embabel.smith.builder.eval.AgenticAgentSpecGenerator;
import org.iromu.embabel.smith.builder.eval.AiPromptRewriter;
import org.iromu.embabel.smith.builder.eval.EvalTask;
import org.iromu.embabel.smith.builder.eval.HarnessAgentSpecGenerator;
import org.iromu.embabel.smith.builder.eval.InvokerFactory;
import org.iromu.embabel.smith.builder.eval.PromptRewriter;
import org.iromu.embabel.smith.builder.eval.SpecDrivenAgentSpecGenerator;
import org.iromu.embabel.smith.builder.publish.PublishTarget;
import org.iromu.embabel.smith.builder.skill.SkillBuildResult;
import org.iromu.embabel.smith.builder.skill.SkillBuilderService;
import org.iromu.embabel.smith.builder.skill.SkillScriptHost;
import org.iromu.embabel.smith.builder.tools.ToolSurface;
import picocli.CommandLine;
import picocli.CommandLine.ArgGroup;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

@Command(name = "build", description = "Build a agent spec from a description and publish it to a source")
public class BuildCommand implements Callable<Integer> {

	@ArgGroup(exclusive = true, multiplicity = "1", heading = "Build input (exactly one of)%n")
	Input input;

	@Option(names = "--extract",
			description = "Run the discovery prompt over --docs first, and build the business-process "
					+ "description it extracts rather than the documents themselves")
	boolean extract;

	@Option(names = "--out", required = true,
			description = "Source URI to publish to: file:<abs-path> (folder: alias) or git:<url>[#ref]")
	String out;

	@Option(names = "--max-refine", description = "Maximum refinement rounds (default ${DEFAULT-VALUE})")
	int maxRefine = BuildOptions.DEFAULT_MAX_REFINE;

	@Option(names = "--min-lift", description = "Skill lift the with/without-skill gate requires "
			+ "(default ${DEFAULT-VALUE}); accepted on an agent-spec build and unused there")
	double minLift = BuildOptions.DEFAULT_MIN_LIFT;

	@Option(names = "--max-inspect", description = "Skill inspection redrafts the gate is allowed to ask for "
			+ "(default ${DEFAULT-VALUE}); accepted on an agent-spec build and unused there")
	int maxInspect = BuildOptions.DEFAULT_MAX_INSPECT;

	@Option(names = "--full-inspection", description = "Also run the skill checks that need an external scanner "
			+ "(skillspector, gitleaks, bandit, semgrep); only useful where those tools are installed")
	boolean fullInspection;

	@Option(names = "--overwrite", description = "Overwrite an existing spec or skill of the same name")
	boolean overwrite;

	@Option(names = "--push",
			description = "Push the git commit to the remote — a git target refuses to publish without it, "
					+ "because a no-push commit would die with the publisher's temporary clone; folder targets ignore it")
	boolean push;

	@Option(names = "--technique", converter = TechniqueConverter.class,
			description = "Generation technique: single-shot (default, one model call emits the spec) "
					+ "or embabel (the Embabel NL compiler)")
	GenerationTechnique technique = GenerationTechnique.SINGLE_SHOT;

	@Option(names = "--flow", converter = FlowConverter.class,
			description = "What drives the build: java "
					+ "(default, the Java stages issue the generation call), spec (the builder's own "
					+ "builder-spec-one-shot spec issues it; its step declares the validate tool group, which "
					+ "the builder registers, so the step can call the validator), agentic (the builder's "
					+ "builder-agentic-blueprint spec issues it over two steps that read the build's documents "
					+ "and library through tools, and the build runs the validator and the scanner on each "
					+ "draft itself, re-asking with the findings when they report something), or harness (the "
					+ "builder's own builder-harness spec issues it over three steps that decide what to read "
					+ "next from the document roots this command opened, under the same forced checks)")
	BuildFlow flow = BuildFlow.JAVA;

	@Option(names = "--target", converter = TargetConverter.class,
			description = "Output target: agent-spec (default, an executable spec) or skill "
					+ "(a SKILL.md validated by the with/without-skill lift)")
	BuildTarget target = BuildTarget.AGENT_SPEC;

	private final AgentPlatform platform;

	private final Ai ai;

	// Must be the injected bean: the tool groups captured the context's ToolSurface at
	// startup, so a locally-built surface would be read by nobody.
	private final ToolSurface surface;

	private final SkillScriptExecutionEngine scriptEngine;

	public BuildCommand(AgentPlatform platform, Ai ai, ToolSurface surface) {
		this(platform, ai, surface, null);
	}

	public BuildCommand(AgentPlatform platform, Ai ai, ToolSurface surface, SkillScriptExecutionEngine scriptEngine) {
		this.platform = platform;
		this.ai = ai;
		this.surface = surface;
		this.scriptEngine = scriptEngine;
	}

	protected BuilderService newService(Path scratch) {
		AgentSpecInvokerFactory invokers = new AgentSpecInvokerFactory(this.platform);
		BuilderAgent agent = new BuilderAgent(generators(invokers), scratch.toString());
		PromptRewriter rewriter = new AiPromptRewriter(this.ai);
		return new BuilderService(agent, invokers, invokers, new SingleShotMultiAgentSpecGenerator(this.ai), rewriter,
				defaultEvalTasks());
	}

	protected Map<GenerationTechnique, AgentSpecGenerator> generators(InvokerFactory invokers) {
		if (this.flow == BuildFlow.SPEC) {
			return Map.of(GenerationTechnique.SINGLE_SHOT,
					new SpecDrivenAgentSpecGenerator(invokers, SpecDrivenAgentSpecGenerator.builderSpec()));
		}
		if (this.flow == BuildFlow.AGENTIC) {
			openToolSurface();
			return Map.of(GenerationTechnique.SINGLE_SHOT,
					new AgenticAgentSpecGenerator(invokers, this.platform, AgenticAgentSpecGenerator.builderSpec()));
		}
		if (this.flow == BuildFlow.HARNESS) {
			openToolSurface();
			return Map.of(GenerationTechnique.SINGLE_SHOT, new HarnessAgentSpecGenerator(invokers, this.platform));
		}
		return AgentSpecGenerators.production(this.ai, this.platform);
	}

	// startRun() scopes the harness flow's cross-invocation document dedupe to this
	// build, not to whatever the process built last.
	private void openToolSurface() {
		this.surface.startRun();
		this.surface.openedTo((this.input.docs != null) ? List.of(Path.of(this.input.docs)) : List.of());
		this.surface.openedLibrary(libraryOf(this.out));
	}

	private static Path libraryOf(String out) {
		try {
			PublishTarget target = PublishTarget.parse(out);
			return (target.type() == PublishTarget.Type.FOLDER) ? Path.of(target.location()) : null;
		}
		catch (IllegalArgumentException ex) {
			// Already reported by the publish path; the library is simply nothing here.
			return null;
		}
	}

	private static String specOf(BuildFlow flow) {
		if (flow == BuildFlow.AGENTIC) {
			return AgenticAgentSpecGenerator.builderSpec().toString();
		}
		if (flow == BuildFlow.HARNESS) {
			return HarnessAgentSpecGenerator.builderSpec().toString();
		}
		return SpecDrivenAgentSpecGenerator.builderSpec().toString();
	}

	private static List<EvalTask> defaultEvalTasks() {
		return EvalTask.smokeDefault();
	}

	protected SkillBuilderService newSkillService() {
		SkillScriptHost host = (this.scriptEngine != null) ? new SkillScriptHost(this.scriptEngine) : null;
		return new SkillBuilderService(new AiSpecPromptCaller(this.ai), host);
	}

	protected ProcessExtractor newExtractor() {
		return new ProcessExtractor(new AiSpecPromptCaller(this.ai));
	}

	private String resolveDescription() {
		if (this.input.docs == null) {
			return this.input.description;
		}
		String corpus = new BlueprintLoader().resolve(null, this.input.docs);
		String description = this.extract ? newExtractor().extract(corpus) : corpus;
		if (description == null || description.isBlank()) {
			throw new IllegalStateException(
					"Ingestion produced no build description from the documents at " + this.input.docs);
		}
		return description;
	}

	@Override
	public Integer call() {
		// Enforced here, not declared with @Option(dependsOn): the pinned picocli jar
		// ships no dependency validation at all, so the constraint has no declarative
		// home.
		if (this.extract && this.input.docs == null) {
			System.err.println("Missing required parameter for option '--extract': it applies only to --docs.");
			return 2;
		}
		try {
			// Checked here, before the documents are read and before --extract spends a
			// call: a combination with nothing to run is a refusal, not a fallback
			// (design D4). Inside the try because naming the spec means resolving it,
			// and a spec that cannot be resolved is then a build failure with a message
			// rather than a throwable escaping the command.
			if (this.flow != BuildFlow.JAVA && this.technique == GenerationTechnique.EMBABEL) {
				System.err.println("Refusing '--flow " + this.flow.id() + " --technique embabel' before any"
						+ " model call: the " + this.flow.id() + " flow runs " + specOf(this.flow) + ", whose"
						+ " steps are the single-shot prompt, and there is no spec for the Embabel NL compiler."
						+ " Running the single-shot prompt instead would make the flow flag a lie, so nothing falls"
						+ " back either. Use '--flow " + this.flow.id() + "' with '--technique single-shot', or"
						+ " '--flow java --technique embabel'.");
				return 1;
			}
			PublishTarget target = PublishTarget.parse(this.out);
			BuildOptions options = new BuildOptions(this.maxRefine, BuildOptions.DEFAULT_SCORE_GATE, this.overwrite,
					this.push, this.technique, this.target, this.minLift, null, this.maxInspect, this.fullInspection);
			String description = resolveDescription();
			return (options.target() == BuildTarget.SKILL) ? buildSkill(description, target, options)
					: buildAgentSpec(description, target, options);
		}
		catch (Exception ex) {
			System.err.println((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
			return 1;
		}
	}

	private Integer buildSkill(String description, PublishTarget target, BuildOptions options) {
		SkillBuildResult result = newSkillService().build(description, target, options);
		System.out.print(result.report());
		return result.isBuilt() ? 0 : 1;
	}

	private Integer buildAgentSpec(String description, PublishTarget target, BuildOptions options) {
		// The scratch dir is only used by the BuilderAgent write step; delete it once the
		// build is done so we don't leak a temp dir per invocation.
		Path scratch;
		try {
			scratch = Files.createTempDirectory("embabel-smith-builder-scratch-");
		}
		catch (IOException ex) {
			System.err.println("cannot create builder scratch dir: " + ex.getMessage());
			return 1;
		}
		try {
			BuildResult result = newService(scratch).build(description, target, options).withFlow(this.flow);
			System.out.print(result.report());
			return result.isBuilt() ? 0 : 1;
		}
		catch (Exception ex) {
			System.err.println((ex.getMessage() == null) ? ex.toString() : ex.getMessage());
			return 1;
		}
		finally {
			deleteTree(scratch);
		}
	}

	private static void deleteTree(Path dir) {
		if (!Files.exists(dir)) {
			return;
		}
		try (var stream = Files.walk(dir)) {
			stream.sorted(Comparator.reverseOrder()).forEach((path) -> {
				try {
					Files.delete(path);
				}
				catch (IOException ignored) {
					// best-effort cleanup; ignore failures
				}
			});
		}
		catch (IOException ignored) {
			// best-effort cleanup; ignore failures
		}
	}

	static class Input {

		@Parameters(index = "0", arity = "0..1", description = "The natural-language description of the spec to build")
		String description;

		@Option(names = "--docs", description = "Directory of business-process documents to build from")
		String docs;

	}

	public static class TechniqueConverter implements CommandLine.ITypeConverter<GenerationTechnique> {

		@Override
		public GenerationTechnique convert(String value) {
			return GenerationTechnique.parse(value);
		}

	}

	public static class TargetConverter implements CommandLine.ITypeConverter<BuildTarget> {

		@Override
		public BuildTarget convert(String value) {
			return BuildTarget.parse(value);
		}

	}

	public static class FlowConverter implements CommandLine.ITypeConverter<BuildFlow> {

		@Override
		public BuildFlow convert(String value) {
			return BuildFlow.parse(value);
		}

	}

}
