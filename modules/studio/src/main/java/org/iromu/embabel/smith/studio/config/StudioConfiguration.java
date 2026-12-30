/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import com.embabel.agent.api.common.Ai;
import com.embabel.agent.api.common.ranking.Ranker;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.skills.script.SkillScriptExecutionEngine;
import com.embabel.common.ai.model.LlmOptions;
import org.iromu.embabel.smith.builder.BuildOptions;
import org.iromu.embabel.smith.builder.BuilderService;
import org.iromu.embabel.smith.builder.blueprint.BlueprintLoader;
import org.iromu.embabel.smith.builder.blueprint.BusinessProcessDiscovery;
import org.iromu.embabel.smith.builder.blueprint.ProcessExtractor;
import org.iromu.embabel.smith.builder.core.AgentSpecGenerator;
import org.iromu.embabel.smith.builder.core.AgentSpecGenerators;
import org.iromu.embabel.smith.builder.core.AiSpecPromptCaller;
import org.iromu.embabel.smith.builder.core.BuilderAgent;
import org.iromu.embabel.smith.builder.core.GenerationTechnique;
import org.iromu.embabel.smith.builder.core.SingleShotMultiAgentSpecGenerator;
import org.iromu.embabel.smith.builder.core.SpecPromptCaller;
import org.iromu.embabel.smith.builder.eval.AgentSpecInvokerFactory;
import org.iromu.embabel.smith.builder.eval.AiPromptRewriter;
import org.iromu.embabel.smith.builder.eval.EvalTask;
import org.iromu.embabel.smith.builder.eval.InvokerFactory;
import org.iromu.embabel.smith.builder.eval.PromptRewriter;
import org.iromu.embabel.smith.builder.eval.RefinementLoop;
import org.iromu.embabel.smith.builder.improve.BuilderAgentSpecSurface;
import org.iromu.embabel.smith.builder.improve.ImprovementLoop;
import org.iromu.embabel.smith.builder.improve.LoopPublishPolicy;
import org.iromu.embabel.smith.builder.improve.LoopPushDisabledException;
import org.iromu.embabel.smith.builder.publish.FolderPublisher;
import org.iromu.embabel.smith.builder.publish.GitPublisher;
import org.iromu.embabel.smith.builder.publish.PublishTarget;
import org.iromu.embabel.smith.builder.publish.Publisher;
import org.iromu.embabel.smith.builder.skill.SkillBuilderService;
import org.iromu.embabel.smith.builder.skill.SkillScriptHost;
import org.iromu.embabel.smith.modelendpoints.ModelEndpointConfig;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.runtime.trace.JsonlTraceStore;
import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.io.SpecPaths;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specsource.GitSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;
import org.iromu.embabel.smith.studio.build.BuildController;
import org.iromu.embabel.smith.studio.extract.ExtractController;
import org.iromu.embabel.smith.studio.generate.FlowValidator;
import org.iromu.embabel.smith.studio.improve.ImproveTextService;
import org.iromu.embabel.smith.studio.improve.LoopSchedulerState;
import org.iromu.embabel.smith.studio.run.RunController;
import org.iromu.embabel.smith.studio.source.Sources;
import org.iromu.embabel.smith.studio.storage.CostSettingsService;
import org.iromu.embabel.smith.studio.storage.StorageContext;
import org.iromu.embabel.smith.studio.storage.StorageNotConfiguredException;
import org.iromu.embabel.smith.studio.storage.StorageSettingsService;
import org.iromu.embabel.smith.studio.store.AgentSpecSkillFiles;
import org.iromu.embabel.smith.studio.store.EvalController;
import org.iromu.embabel.smith.studio.store.GenerateController;
import org.iromu.embabel.smith.studio.store.GenerateResponse;
import org.iromu.embabel.smith.studio.store.ProcessStore;
import org.iromu.embabel.smith.studio.store.ProcessStoreCandidateStore;
import org.iromu.embabel.smith.studio.store.SimulateController;
import org.iromu.embabel.smith.studio.store.SimulateResponse;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(EmbabelSmithProperties.class)
public class StudioConfiguration {

	private static final String IMPROVE_SOURCE_SETTING = "embabel-smith.studio.improve-source";

	// The default LLM comes from its env var, not embabel.models.default-llm — a
	// no-endpoint boot's placeholder must not read as an operator-chosen model.
	@Bean
	public ModelEndpointConfig modelEndpointConfig(@Value("${OPENAI_CUSTOM_BASE_URL:}") String customBaseUrl,
			@Value("${OPENAI_CUSTOM_API_KEY:}") String customApiKey,
			@Value("${OPENAI_CUSTOM_MODELS:}") String customModels, @Value("${OPENAI_API_KEY:}") String openAiApiKey,
			@Value("${ANTHROPIC_API_KEY:}") String anthropicApiKey,
			@Value("${EMBABEL_MODELS_DEFAULT_LLM:}") String defaultLlm) {
		return ModelEndpointConfig.detect(customBaseUrl, customApiKey, customModels, openAiApiKey, anthropicApiKey,
				defaultLlm);
	}

	@Bean
	public JsonlTraceStore jsonlTraceStore(EmbabelSmithProperties settings) {
		return new JsonlTraceStore(traceFile(settings.traceDir()));
	}

	/**
	 * The local settings document for storage.
	 * @param storageDir the configured storage directory, or empty for the default.
	 * @return the local storage settings document.
	 */
	@Bean
	public StorageSettingsService storageSettingsService(
			@Value("${embabel-smith.studio.storage-dir:}") String storageDir) {
		return new StorageSettingsService(storageRoot(storageDir));
	}

	@Bean
	public CostSettingsService costSettingsService(@Value("${embabel-smith.studio.cost-dir:}") String costDir) {
		return new CostSettingsService(storageRoot(costDir));
	}

	@Bean
	public StorageContext storageContext(StorageSettingsService settingsService, JsonlTraceStore jsonlTraceStore,
			@Value("${embabel-smith.studio.storage.url:}") String url,
			@Value("${embabel-smith.studio.storage.user:}") String user,
			@Value("${embabel-smith.studio.storage.password:}") String password) {
		return new StorageContext(settingsService, jsonlTraceStore, url, user, password);
	}

	@Bean
	public AgentSpecRunService agentSpecRunService(AgentPlatform platform, StorageContext storageContext,
			ObjectProvider<Ranker> rankers) {
		return new AgentSpecRunService(platform, storageContext.traceStore(), rankers.getIfAvailable());
	}

	@Bean
	public BuilderService builderService(AgentPlatform platform, Ai ai, PromptRewriter promptRewriter)
			throws IOException {
		Path scratch = Files.createTempDirectory("embabel-smith-studio-builder-scratch-");
		BuilderAgent agent = new BuilderAgent(AgentSpecGenerators.production(ai, platform), scratch.toString());
		AgentSpecInvokerFactory invokers = new AgentSpecInvokerFactory(platform);
		return new BuilderService(agent, invokers, invokers, new SingleShotMultiAgentSpecGenerator(ai), promptRewriter,
				defaultEvalTasks());
	}

	// 12000 is the budget a full-spec answer needs, so neither generation nor extraction
	// truncates.
	@Bean
	public SpecPromptCaller specPromptCaller(Ai ai) {
		LlmOptions budget = LlmOptions.withDefaults().withTemperature(0.2).withMaxTokens(12000);
		return new AiSpecPromptCaller(ai, budget);
	}

	/**
	 * The eval refiner's model call, on the same model layer as generation.
	 * @param ai the Embabel AI service the rewriter calls through.
	 * @return the prompt rewriter.
	 */
	@Bean
	public PromptRewriter promptRewriter(Ai ai) {
		return new AiPromptRewriter(ai);
	}

	/**
	 * The Improve buttons' model call: one prompt, skill document or script revised on
	 * demand.
	 * @param ai the Embabel AI service the improver calls through.
	 * @return the on-demand text improver.
	 */
	@Bean
	public ImproveTextService improveTextService(Ai ai) {
		return new ImproveTextService(ai);
	}

	/**
	 * The Run pane's model-dependent run.
	 * @param runService the run service to back the Run pane with.
	 * @return the model-dependent run for the Run pane.
	 */
	@Bean
	public RunController.RunFn runFn(AgentSpecRunService runService) {
		return (source, goal, input, planner, tier, model, role) -> runService.run(source, goal, input, planner, tier,
				model, role, null);
	}

	/**
	 * The Author pane's model-dependent build.
	 * @param builderService the builder service to back the Author pane with.
	 * @return the model-dependent build for the Author pane.
	 */
	@Bean
	public BuildController.BuildFn buildFn(BuilderService builderService) {
		return builderService::build;
	}

	/**
	 * The skill target's builder: the same gates the CLI's {@code build --target skill}
	 * runs. A null script host is an ordinary build — the in-JVM script engine is the
	 * builder's own switch, and the studio does not install one.
	 * @param specPromptCaller the builder's model layer.
	 * @param scriptEngines an installed script engine, if anybody installed one.
	 * @return the skill builder service.
	 */
	@Bean
	public SkillBuilderService skillBuilderService(SpecPromptCaller specPromptCaller,
			ObjectProvider<SkillScriptExecutionEngine> scriptEngines) {
		SkillScriptExecutionEngine engine = scriptEngines.getIfAvailable();
		return new SkillBuilderService(specPromptCaller, (engine != null) ? new SkillScriptHost(engine) : null);
	}

	/**
	 * The Author pane's model-dependent skill build.
	 * @param skillBuilderService the skill builder service to back the skill target with.
	 * @return the model-dependent skill build for the Author pane.
	 */
	@Bean
	public BuildController.SkillBuildFn skillBuildFn(SkillBuilderService skillBuilderService) {
		return skillBuilderService::build;
	}

	/**
	 * Resolves a generate blueprint from a description or a path to business-process
	 * docs.
	 * @return the blueprint resolver.
	 */
	@Bean
	public BlueprintLoader blueprintLoader() {
		return new BlueprintLoader();
	}

	@Bean
	public GenerateController.GenerateFn generateFn(Ai ai, AgentPlatform platform) {
		return generateFn(AgentSpecGenerators.production(ai, platform));
	}

	static GenerateController.GenerateFn generateFn(Map<GenerationTechnique, AgentSpecGenerator> generators) {
		return (blueprint, technique, model) -> {
			try {
				AgentSpec spec = generators.get(GenerationTechnique.from(technique)).generate(blueprint, model).spec();
				return GenerateResponse.of(spec, FlowValidator.issues(spec));
			}
			catch (Exception ex) {
				String message = (ex.getMessage() == null) ? ex.toString() : ex.getMessage();
				return GenerateResponse.failed("Generation failed: " + message);
			}
		};
	}

	/**
	 * The durable store for generated specs and discovery history.
	 * @param storageContext the storage binding to back the store with.
	 * @return the durable process store.
	 */
	@Bean
	public ProcessStore processStore(StorageContext storageContext) {
		return new ProcessStore(storageContext);
	}

	@Bean
	public ProcessExtractor processExtractor(SpecPromptCaller specPromptCaller) {
		return new ProcessExtractor(specPromptCaller);
	}

	@Bean
	public ExtractController.ExtractFn extractFn(ProcessExtractor extractor) {
		return extractor::extract;
	}

	@Bean
	public SimulateController.SimulateFn simulateFn(AgentSpecRunService runService, ProcessStore store) {
		return simulateFn(runService, store, new AgentSpecWriter());
	}

	// The in-memory model carries no skills: without restoring the studio's stored skill
	// files the rewritten spec declares references it carries nothing for, and the folder
	// source refuses it.
	static SimulateController.SimulateFn simulateFn(AgentSpecRunService runService, ProcessStore store,
			AgentSpecWriter writer) {
		return (spec, input, model) -> {
			Path tmp = null;
			try {
				// A folder source scans immediate subdirectories for specs, so the spec
				// must live in its own named subdirectory, not at the folder root.
				tmp = Files.createTempDirectory("embabel-smith-simulate-");
				String name = (spec.name() == null || spec.name().isBlank()) ? "spec" : spec.name();
				// The posted spec's name is untrusted input: it must not resolve outside
				// the throwaway folder.
				Path specDir = writer.write(spec, SpecPaths.resolveUnder(tmp, name));
				restoreStoredSkillFiles(store, spec.name(), specDir);
				AgentSpecRunService.RunResult result = runService.run("folder:" + tmp, spec.goal().name(), input,
						"GOAP", TrustTier.HIGH, model);
				return SimulateResponse.of(result);
			}
			catch (IOException ex) {
				throw new IllegalStateException("Simulate setup failed: " + ex.getMessage(), ex);
			}
			finally {
				// The run reads the spec synchronously, so nothing outlives the call.
				if (tmp != null) {
					deleteTree(tmp);
				}
			}
		};
	}

	private static void deleteTree(Path root) {
		try (var files = Files.walk(root)) {
			files.sorted(Comparator.reverseOrder()).forEach((p) -> {
				try {
					Files.deleteIfExists(p);
				}
				catch (IOException ignored) {
					// Best-effort cleanup of the temp simulate directory.
				}
			});
		}
		catch (IOException ignored) {
			// Best-effort cleanup.
		}
	}

	private static void restoreStoredSkillFiles(ProcessStore store, String specName, Path specDir) throws IOException {
		if ((specName == null) || specName.isBlank()) {
			return;
		}
		Map<String, String> files;
		try {
			files = store.loadAgentSpecFiles(specName);
		}
		catch (StorageNotConfiguredException ex) {
			return;
		}
		AgentSpecSkillFiles.restore(files, specDir);
	}

	/**
	 * Loads business-process docs from a path or repo URL for the discovery/ingest step.
	 * @return the business-process docs loader.
	 */
	@Bean
	public BusinessProcessDiscovery businessProcessDiscovery() {
		return new BusinessProcessDiscovery();
	}

	@Bean
	public EvalController.EvalFn evalFn(AgentPlatform platform, PromptRewriter promptRewriter) {
		InvokerFactory invokerFactory = new AgentSpecInvokerFactory(platform);
		return (spec, tasks, model) -> new RefinementLoop(invokerFactory, promptRewriter, tasks,
				BuildOptions.DEFAULT_SCORE_GATE, BuildOptions.DEFAULT_MAX_REFINE, model)
			.refine(spec);
	}

	@Bean
	public SpecSource improveSource(@Value("${embabel-smith.studio.improve-source:}") String improveSource,
			EmbabelSmithProperties settings, @Value("${embabel-smith.studio.source-cache-dir:}") String cacheDir)
			throws IOException {
		String uri = improveSource;
		if (uri == null || uri.isBlank()) {
			uri = settings.sourceOr("");
		}
		if (uri == null || uri.isBlank()) {
			// Not SpecFolders: it honours a read-only specs dir, and the loop rewrites
			// the spec it holds — its surface must be writable. Do not "fix" the
			// difference.
			return BuilderAgentSpecSurface.specSource();
		}
		return Sources.parse(uri, cacheRoot(cacheDir));
	}

	// The read source bean is deliberately not consulted: defaulting the destination to
	// it would let an unattended loop overwrite the working checkout.
	@Bean
	public Publisher loopPublisher(SpecSource improveSource,
			@Value("${embabel-smith.studio.improve-source:}") String improveSourceUri, EmbabelSmithProperties settings,
			@Value("${embabel-smith.studio.source-cache-dir:}") String cacheDir) {
		String uri = improveSourceUri(improveSourceUri, settings);
		if (uri == null || uri.isBlank()) {
			// The destination is a decision, not a default.
			return (unit, overwrite, push) -> {
				throw new LoopPushDisabledException("Candidate for '" + unit.name()
						+ "' was not published: no improve source is configured, so the loop has no durable "
						+ "destination to write it to. Set " + IMPROVE_SOURCE_SETTING
						+ " to a folder: or git: destination. The candidate stays pending.");
			};
		}
		return publisherFor(uri, cacheRoot(cacheDir));
	}

	@Bean
	public ImprovementLoop improvementLoop(SpecSource improveSource, StorageContext storageContext,
			PromptRewriter promptRewriter, AgentPlatform platform, Publisher loopPublisher,
			LoopPublishPolicy loopPublishPolicy,
			@Value("${embabel-smith.studio.loop.auto-publish:false}") boolean autoPublish) {
		InvokerFactory invokerFactory = new AgentSpecInvokerFactory(platform);
		// Always hold: auto-publish is applied at the LoopService layer so the toggle is
		// live.
		return new ImprovementLoop(improveSource, storageContext.traceStore(), promptRewriter, invokerFactory,
				defaultEvalTasks(), loopPublisher, loopPublishPolicy, false);
	}

	// Push is deliberately not runtime-toggleable; the store keeps the version the
	// destination replaced.
	@Bean
	public LoopPublishPolicy loopPublishPolicy(@Value("${embabel-smith.studio.loop.push:false}") boolean push,
			@Value("${embabel-smith.studio.improve-source:}") String improveSourceUri, EmbabelSmithProperties settings,
			ProcessStore specStore) {
		return new LoopPublishPolicy(push, improveSourceUri(improveSourceUri, settings),
				new ProcessStoreCandidateStore(specStore));
	}

	@Bean
	public LoopSchedulerState loopSchedulerState(
			@Value("${embabel-smith.studio.loop.auto-publish:false}") boolean autoPublish) {
		return new LoopSchedulerState(autoPublish);
	}

	private static Publisher publisherFor(String uri, Path cacheRoot) {
		PublishTarget target = PublishTarget.parse(uri);
		return switch (target.type()) {
			case FOLDER -> new FolderPublisher(target);
			case GIT -> new GitPublisher(target);
		};
	}

	private static List<EvalTask> defaultEvalTasks() {
		return EvalTask.smokeDefault();
	}

	private static String improveSourceUri(String improveSourceUri, EmbabelSmithProperties settings) {
		return (improveSourceUri != null && !improveSourceUri.isBlank()) ? improveSourceUri : settings.sourceOr("");
	}

	private static Path traceFile(String traceDir) {
		if (traceDir == null || traceDir.isBlank()) {
			return JsonlTraceStore.defaultPath();
		}
		return expandHome(traceDir.trim()).resolve("runs.jsonl");
	}

	private static Path cacheRoot(String configured) {
		if (configured == null || configured.isBlank()) {
			return GitSpecSource.defaultCacheRoot();
		}
		return expandHome(configured.trim());
	}

	private static Path storageRoot(String configured) {
		if (configured != null && !configured.isBlank()) {
			return expandHome(configured.trim());
		}
		return Path.of(System.getProperty("user.home"), ".embabel-smith", "studio");
	}

	private static Path expandHome(String p) {
		if (p.equals("~")) {
			return Path.of(System.getProperty("user.home"));
		}
		if (p.startsWith("~/")) {
			return Path.of(System.getProperty("user.home"), p.substring(2));
		}
		return Path.of(p);
	}

}
