/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.embabel.agent.api.common.Ai;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.common.ai.model.LlmOptions;
import com.embabel.smith.builder.BuildOptions;
import com.embabel.smith.builder.BuilderService;
import com.embabel.smith.builder.blueprint.BlueprintLoader;
import com.embabel.smith.builder.blueprint.BusinessProcessDiscovery;
import com.embabel.smith.builder.blueprint.ProcessExtractor;
import com.embabel.smith.builder.core.AgentSpecGenerator;
import com.embabel.smith.builder.core.AgentSpecGenerators;
import com.embabel.smith.builder.core.AiSpecPromptCaller;
import com.embabel.smith.builder.core.BuilderAgent;
import com.embabel.smith.builder.core.GenerationTechnique;
import com.embabel.smith.builder.core.SingleShotAgentsPackGenerator;
import com.embabel.smith.builder.core.SpecPromptCaller;
import com.embabel.smith.builder.eval.AgentSpecInvokerFactory;
import com.embabel.smith.builder.eval.AiPromptRewriter;
import com.embabel.smith.builder.eval.EvalTask;
import com.embabel.smith.builder.eval.InvokerFactory;
import com.embabel.smith.builder.eval.PromptRewriter;
import com.embabel.smith.builder.eval.RefinementLoop;
import com.embabel.smith.builder.improve.BuilderPackSurface;
import com.embabel.smith.builder.improve.ImprovementLoop;
import com.embabel.smith.builder.improve.LoopPublishPolicy;
import com.embabel.smith.builder.improve.LoopPushDisabledException;
import com.embabel.smith.builder.publish.FolderPublisher;
import com.embabel.smith.builder.publish.GitPublisher;
import com.embabel.smith.builder.publish.PublishTarget;
import com.embabel.smith.builder.publish.Publisher;
import com.embabel.smith.common.config.ModelEndpointConfig;
import com.embabel.smith.common.io.AgentSpecWriter;
import com.embabel.smith.common.model.AgentSpec;
import com.embabel.smith.runtime.AgentSpecRunService;
import com.embabel.smith.runtime.core.TrustTier;
import com.embabel.smith.runtime.trace.JsonlTraceStore;
import com.embabel.smith.specsource.GitSpecSource;
import com.embabel.smith.specsource.SpecSource;
import com.embabel.smith.studio.generate.FlowValidator;
import com.embabel.smith.studio.loop.LoopSchedulerState;
import com.embabel.smith.studio.rest.BuildController;
import com.embabel.smith.studio.rest.EvalController;
import com.embabel.smith.studio.rest.ExtractController;
import com.embabel.smith.studio.rest.GenerateController;
import com.embabel.smith.studio.rest.RunController;
import com.embabel.smith.studio.rest.SimulateController;
import com.embabel.smith.studio.rest.Sources;
import com.embabel.smith.studio.rest.dto.GenerateResponse;
import com.embabel.smith.studio.rest.dto.SimulateResponse;
import com.embabel.smith.studio.storage.CostSettingsService;
import com.embabel.smith.studio.storage.StorageContext;
import com.embabel.smith.studio.storage.StorageNotConfiguredException;
import com.embabel.smith.studio.storage.StorageSettingsService;
import com.embabel.smith.studio.store.PackSkillFiles;
import com.embabel.smith.studio.store.ProcessStore;
import com.embabel.smith.studio.store.ProcessStoreCandidateStore;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Wires the production cores as beans for the studio. The loop is always constructed in
 * <em>hold</em> mode; auto-publish is toggled at runtime by the
 * {@link com.embabel.smith.studio.loop.LoopService}.
 *
 * @author Ivan Rodriguez
 */
@Configuration
@EnableScheduling
public class StudioConfiguration {

	private static final String IMPROVE_SOURCE_SETTING = "smith.studio.improve-source";

	/**
	 * The detected model endpoint. The default LLM is read from its env var rather than
	 * the resolved {@code embabel.models.default-llm}, so the inert placeholder for a
	 * no-endpoint boot does not read as an operator-chosen model.
	 * @param customBaseUrl the resolved {@code OPENAI_CUSTOM_BASE_URL}.
	 * @param customApiKey the resolved {@code OPENAI_CUSTOM_API_KEY}.
	 * @param customModels the resolved {@code OPENAI_CUSTOM_MODELS}.
	 * @param openAiApiKey the resolved {@code OPENAI_API_KEY}.
	 * @param anthropicApiKey the resolved {@code ANTHROPIC_API_KEY}.
	 * @param defaultLlm the resolved {@code EMBABEL_MODELS_DEFAULT_LLM}.
	 * @return the detected model endpoint.
	 */
	@Bean
	public ModelEndpointConfig modelEndpointConfig(@Value("${OPENAI_CUSTOM_BASE_URL:}") String customBaseUrl,
			@Value("${OPENAI_CUSTOM_API_KEY:}") String customApiKey,
			@Value("${OPENAI_CUSTOM_MODELS:}") String customModels, @Value("${OPENAI_API_KEY:}") String openAiApiKey,
			@Value("${ANTHROPIC_API_KEY:}") String anthropicApiKey,
			@Value("${EMBABEL_MODELS_DEFAULT_LLM:}") String defaultLlm) {
		return ModelEndpointConfig.detect(customBaseUrl, customApiKey, customModels, openAiApiKey, anthropicApiKey,
				defaultLlm);
	}

	/**
	 * The JSONL file trace store — the default
	 * {@link com.embabel.smith.common.trace.TraceStore} backend.
	 * @param traceDir the configured trace directory, or empty for the default.
	 * @return the JSONL file trace store.
	 */
	@Bean
	public JsonlTraceStore jsonlTraceStore(@Value("${smith.studio.trace-dir:}") String traceDir) {
		return new JsonlTraceStore(traceFile(traceDir));
	}

	/**
	 * The local settings document for storage.
	 * @param storageDir the configured storage directory, or empty for the default.
	 * @return the local storage settings document.
	 */
	@Bean
	public StorageSettingsService storageSettingsService(@Value("${smith.studio.storage-dir:}") String storageDir) {
		return new StorageSettingsService(storageRoot(storageDir));
	}

	/**
	 * The local settings document for the per-model step prices the Cost pane edits.
	 * Shares the storage settings' directory: read before any database is reachable.
	 * @param costDir the configured settings directory, or empty for the default.
	 * @return the local cost settings document.
	 */
	@Bean
	public CostSettingsService costSettingsService(@Value("${smith.studio.cost-dir:}") String costDir) {
		return new CostSettingsService(storageRoot(costDir));
	}

	/**
	 * The hot-swappable storage binding and the selected trace backend.
	 * @param settingsService the local storage settings document.
	 * @param jsonlTraceStore the JSONL file trace store.
	 * @param url the configured database URL, or empty for local.
	 * @param user the configured database user.
	 * @param password the configured database password.
	 * @return the hot-swappable storage binding.
	 */
	@Bean
	public StorageContext storageContext(StorageSettingsService settingsService, JsonlTraceStore jsonlTraceStore,
			@Value("${smith.studio.storage.url:}") String url, @Value("${smith.studio.storage.user:}") String user,
			@Value("${smith.studio.storage.password:}") String password) {
		return new StorageContext(settingsService, jsonlTraceStore, url, user, password);
	}

	@Bean
	public AgentSpecRunService agentSpecRunService(AgentPlatform platform, StorageContext storageContext) {
		return new AgentSpecRunService(platform, storageContext.traceStore());
	}

	@Bean
	public BuilderService builderService(AgentPlatform platform, Ai ai, PromptRewriter promptRewriter)
			throws IOException {
		Path scratch = Files.createTempDirectory("smith-studio-builder-scratch-");
		BuilderAgent agent = new BuilderAgent(AgentSpecGenerators.production(ai, platform), scratch.toString());
		AgentSpecInvokerFactory invokers = new AgentSpecInvokerFactory(platform);
		return new BuilderService(agent, invokers, invokers, new SingleShotAgentsPackGenerator(ai), promptRewriter,
				defaultEvalTasks());
	}

	/**
	 * The model caller generation and extraction share, with the budget a full-spec
	 * answer needs so neither truncates.
	 * @param ai the Embabel AI service both calls go through.
	 * @return the shared model caller.
	 */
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
	 * The Run pane's model-dependent run.
	 * @param runService the run service to back the Run pane with.
	 * @return the model-dependent run for the Run pane.
	 */
	@Bean
	public RunController.RunFn runFn(AgentSpecRunService runService) {
		return runService::run;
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
	 * Resolves a generate blueprint from a description or a path to business-process
	 * docs.
	 * @return the blueprint resolver.
	 */
	@Bean
	public BlueprintLoader blueprintLoader() {
		return new BlueprintLoader();
	}

	/**
	 * The workspace's model-dependent generation. Both techniques are the builder's
	 * engine — the studio owns no generator.
	 * @param ai the Embabel AI service both techniques call through.
	 * @param platform the platform, which provides the shared type dictionary.
	 * @return the model-dependent generation for the workspace.
	 */
	@Bean
	public GenerateController.GenerateFn generateFn(Ai ai, AgentPlatform platform) {
		return generateFn(AgentSpecGenerators.production(ai, platform));
	}

	/**
	 * The dispatch over the builder's generators: any value other than {@code embabel}
	 * means the single-shot default. A generator failure is a structured failure, not an
	 * exception.
	 * @param generators the builder's generators, keyed by technique.
	 * @return the model-dependent generation for the workspace.
	 */
	static GenerateController.GenerateFn generateFn(Map<GenerationTechnique, AgentSpecGenerator> generators) {
		return (blueprint, technique, model) -> {
			try {
				AgentSpec pack = generators.get(GenerationTechnique.from(technique)).generate(blueprint, model).pack();
				return GenerateResponse.of(pack, FlowValidator.issues(pack));
			}
			catch (Exception ex) {
				String message = (ex.getMessage() == null) ? ex.toString() : ex.getMessage();
				return GenerateResponse.failed("Generation failed: " + message);
			}
		};
	}

	/**
	 * The durable store for generated packs and discovery history.
	 * @param storageContext the storage binding to back the store with.
	 * @return the durable process store.
	 */
	@Bean
	public ProcessStore processStore(StorageContext storageContext) {
		return new ProcessStore(storageContext);
	}

	/**
	 * The model-based process extraction: the builder's discovery prompt through the
	 * shared model caller.
	 * @param specPromptCaller the model caller to run the discovery prompt through.
	 * @return the model-based process extraction.
	 */
	@Bean
	public ProcessExtractor processExtractor(SpecPromptCaller specPromptCaller) {
		return new ProcessExtractor(specPromptCaller);
	}

	/**
	 * The workspace's model-based extraction: a docs corpus to a business-process
	 * description.
	 * @param extractor the extractor to run.
	 * @return the model-based extraction for the workspace.
	 */
	@Bean
	public ExtractController.ExtractFn extractFn(ProcessExtractor extractor) {
		return extractor::extract;
	}

	/**
	 * The workspace's dry-run: write the pack to a temp folder, restore the skill files
	 * the studio stored for it, and run it through the run service.
	 * @param runService the run service to dry-run the pack through.
	 * @param store the store holding the pack's skill files, keyed by pack name.
	 * @return the model-dependent dry-run for the workspace.
	 */
	@Bean
	public SimulateController.SimulateFn simulateFn(AgentSpecRunService runService, ProcessStore store) {
		return simulateFn(runService, store, new AgentSpecWriter());
	}

	/**
	 * The simulate seam: the pack is written to a throwaway folder and run through the
	 * run service. The in-memory model carries no skills, so the skill files the studio
	 * stored for the pack are restored under it — without them the rewritten pack
	 * declares references it carries nothing for, and the folder source refuses it.
	 * @param runService the run service to dry-run the pack through.
	 * @param store the store holding the pack's skill files, keyed by pack name.
	 * @param writer the writer materializing the pack to disk.
	 * @return the model-dependent dry-run for the workspace.
	 */
	static SimulateController.SimulateFn simulateFn(AgentSpecRunService runService, ProcessStore store,
			AgentSpecWriter writer) {
		return (pack, input, model) -> {
			try {
				// A folder source scans immediate subdirectories for packs, so the pack
				// must live in its own named subdirectory, not at the folder root.
				Path tmp = Files.createTempDirectory("smith-simulate-");
				String name = (pack.name() == null || pack.name().isBlank()) ? "pack" : pack.name();
				Path packDir = writer.write(pack, tmp.resolve(name));
				restoreStoredSkillFiles(store, pack.name(), packDir);
				AgentSpecRunService.RunResult result = runService.run("folder:" + tmp, pack.goal().name(), input,
						"GOAP", TrustTier.STANDARD, model);
				return SimulateResponse.of(result);
			}
			catch (IOException ex) {
				throw new IllegalStateException("Simulate setup failed: " + ex.getMessage(), ex);
			}
		};
	}

	/**
	 * Writes the skill files the studio stored for this pack back under the pack
	 * directory just written. A pack with no name, or one whose files were never stored,
	 * restores nothing; an unbound storage has nothing stored, and says so rather than
	 * failing the simulate — the pack on screen came from somewhere else, and a run that
	 * declares references it carries nothing for is refused by the source with its own
	 * clear message.
	 * @param store the store holding the pack's skill files.
	 * @param packName the pack's name, or {@code null} when it has none.
	 * @param packDir the pack directory to restore under.
	 * @throws IOException when a stored file cannot be written.
	 */
	private static void restoreStoredSkillFiles(ProcessStore store, String packName, Path packDir) throws IOException {
		if ((packName == null) || packName.isBlank()) {
			return;
		}
		Map<String, String> files;
		try {
			files = store.loadPackFiles(packName);
		}
		catch (StorageNotConfiguredException ex) {
			return;
		}
		PackSkillFiles.restore(files, packDir);
	}

	/**
	 * Loads business-process docs from a path or repo URL for the discovery/ingest step.
	 * @return the business-process docs loader.
	 */
	@Bean
	public BusinessProcessDiscovery businessProcessDiscovery() {
		return new BusinessProcessDiscovery();
	}

	/**
	 * The Eval pane's model-dependent evaluation: a bounded eval → refine loop.
	 * @param platform the agent platform the eval runs on.
	 * @param promptRewriter the model call the refiner revises prompts with.
	 * @return the model-dependent evaluation for the Eval pane.
	 */
	@Bean
	public EvalController.EvalFn evalFn(AgentPlatform platform, PromptRewriter promptRewriter) {
		InvokerFactory invokerFactory = new AgentSpecInvokerFactory(platform);
		return (pack, tasks, model) -> new RefinementLoop(invokerFactory, promptRewriter, tasks,
				BuildOptions.DEFAULT_SCORE_GATE, BuildOptions.DEFAULT_MAX_REFINE, model)
			.refine(pack);
	}

	/**
	 * The source the improvement loop watches and refines: the configured improve source,
	 * else the first configured source, else the builder's own pack sources.
	 * @param improveSource the configured improve source URI, or empty for the default.
	 * @param sources the comma-separated configured sources.
	 * @param cacheDir the configured source cache directory.
	 * @return the improve source.
	 * @throws IllegalStateException when nothing is configured and this process has no
	 * checkout to point at.
	 */
	@Bean
	public SpecSource improveSource(@Value("${smith.studio.improve-source:}") String improveSource,
			@Value("${smith.studio.sources:}") String sources,
			@Value("${smith.studio.source-cache-dir:}") String cacheDir) throws IOException {
		String uri = improveSource;
		if (uri == null || uri.isBlank()) {
			uri = firstSource(sources);
		}
		if (uri == null || uri.isBlank()) {
			// Not smith-common's SpecFolders: that honours the read-only SMITH_SPECS_DIR
			// /
			// smith.specs.dir fallback, and the loop rewrites the pack it holds, so its
			// surface must be a writable source tree. Do not "fix" the difference.
			return BuilderPackSurface.specSource();
		}
		return Sources.parse(uri, cacheRoot(cacheDir));
	}

	/**
	 * The publisher the improvement loop writes an approved candidate to: the configured
	 * improve source, refusing the publish when none is set. It deliberately ignores the
	 * {@link #improveSource} bean — defaulting the destination to the loop's read source
	 * would let an unattended loop overwrite the working checkout's pack sources.
	 * @param improveSource the improve source the loop watches; not consulted here, the
	 * URI decides the destination.
	 * @param improveSourceUri the configured improve source URI, or empty.
	 * @param sources the comma-separated configured sources.
	 * @param cacheDir the configured source cache directory.
	 * @return the loop's publisher.
	 */
	@Bean
	public Publisher loopPublisher(SpecSource improveSource,
			@Value("${smith.studio.improve-source:}") String improveSourceUri,
			@Value("${smith.studio.sources:}") String sources,
			@Value("${smith.studio.source-cache-dir:}") String cacheDir) {
		String uri = improveSourceUri(improveSourceUri, sources);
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
			@Value("${smith.studio.loop.auto-publish:false}") boolean autoPublish) {
		InvokerFactory invokerFactory = new AgentSpecInvokerFactory(platform);
		// Always hold: auto-publish is applied at the LoopService layer so the toggle is
		// live.
		return new ImprovementLoop(improveSource, storageContext.traceStore(), promptRewriter, invokerFactory,
				defaultEvalTasks(), loopPublisher, loopPublishPolicy, false);
	}

	/**
	 * The loop's publish policy. It also records each published candidate in the store,
	 * which is where the version the destination folder replaced survives. Push is
	 * deliberately not runtime-toggleable.
	 * @param push the configured value of {@code smith.studio.loop.push}.
	 * @param improveSourceUri the configured improve source URI, or empty for the
	 * default.
	 * @param sources the comma-separated configured sources.
	 * @param packStore the store a published candidate is recorded in.
	 * @return the loop's publish policy.
	 */
	@Bean
	public LoopPublishPolicy loopPublishPolicy(@Value("${smith.studio.loop.push:false}") boolean push,
			@Value("${smith.studio.improve-source:}") String improveSourceUri,
			@Value("${smith.studio.sources:}") String sources, ProcessStore packStore) {
		return new LoopPublishPolicy(push, improveSourceUri(improveSourceUri, sources),
				new ProcessStoreCandidateStore(packStore));
	}

	@Bean
	public LoopSchedulerState loopSchedulerState(
			@Value("${smith.studio.loop.auto-publish:false}") boolean autoPublish) {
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

	/**
	 * The URI the loop publishes to: the explicit improve source, else the first
	 * configured source.
	 * @param improveSourceUri the configured improve source URI, or empty.
	 * @param sources the comma-separated configured sources.
	 * @return the improve-source URI, possibly null or blank when none is configured.
	 */
	private static String improveSourceUri(String improveSourceUri, String sources) {
		return (improveSourceUri != null && !improveSourceUri.isBlank()) ? improveSourceUri : firstSource(sources);
	}

	private static String firstSource(String sources) {
		if (sources == null) {
			return null;
		}
		for (String s : sources.split(",")) {
			if (!s.isBlank()) {
				return s.trim();
			}
		}
		return null;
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

	/**
	 * The storage settings root: a configured dir, or the persistent
	 * {@code ~/.smith/studio} default.
	 * @param configured the configured storage directory, or empty for the default.
	 * @return the storage settings root.
	 */
	private static Path storageRoot(String configured) {
		if (configured != null && !configured.isBlank()) {
			return expandHome(configured.trim());
		}
		return Path.of(System.getProperty("user.home"), ".smith", "studio");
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
