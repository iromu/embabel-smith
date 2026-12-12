/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.unified.config;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.api.common.Ai;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.spec.compile.AgentCompilationResult;
import com.embabel.agent.spec.model.PromptedActionSpec;
import com.embabel.common.ai.model.LlmOptions;
import org.iromu.embabel.smith.common.model.ActionStepSpec;
import org.iromu.embabel.smith.common.model.AgentSpec;
import org.iromu.embabel.smith.common.model.DraftQuality;
import org.iromu.embabel.smith.composer.SpecNode;
import org.iromu.embabel.smith.lifecycle.LiveEvalRunner;
import org.iromu.embabel.smith.modelendpoints.ModelEndpointConfig;
import org.iromu.embabel.smith.nlcompile.NlCompileRunner;
import org.iromu.embabel.smith.refinement.RefinementRunner;
import org.iromu.embabel.smith.retrieval.embedding.Embedder;
import org.iromu.embabel.smith.retrieval.embedding.MiniLmEmbedder;
import org.iromu.embabel.smith.retrieval.embedding.RealEmbeddingScorer;
import org.iromu.embabel.smith.retrieval.scale.LexicalScorer;
import org.iromu.embabel.smith.runtime.SpecRunner;
import org.iromu.embabel.smith.unified.AuthorController;
import org.iromu.embabel.smith.unified.EvalController;
import org.iromu.embabel.smith.unified.LifecycleController;
import org.iromu.embabel.smith.unified.RunController;
import org.iromu.embabel.smith.unified.ScorerBinding;
import org.iromu.embabel.smith.unified.SpecCatalog;
import org.iromu.embabel.smith.unified.dto.ActionInfo;
import org.iromu.embabel.smith.unified.dto.AuthorDraft;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wires the env-driven model endpoint and the endpoint-gated pane collaborators — the
 * model-dependent calls each gated controller makes behind its seam. The offline panes
 * need no wiring here: their controllers delegate straight to the pure POC model. Keeping
 * the model calls here (rather than in the controllers) is what makes the
 * endpoint-present path testable with a stub.
 *
 * @author Ivan Rodriguez
 */
@Configuration
public class PanesConfiguration {

	@Bean
	public ModelEndpointConfig modelEndpointConfig(@Value("${OPENAI_CUSTOM_BASE_URL:}") String baseUrl,
			@Value("${OPENAI_CUSTOM_API_KEY:}") String apiKey, @Value("${OPENAI_CUSTOM_MODELS:}") String models,
			@Value("${EMBABEL_MODELS_DEFAULT_LLM:}") String defaultLlm) {
		return new ModelEndpointConfig(baseUrl, apiKey, models, defaultLlm);
	}

	/**
	 * The active retrieval scorer (the shared {@code SpecScorer} seam). Default: the
	 * offline lexical scorer. Opt-in: {@code builder.scorer=embedding} wires POC 20's
	 * real ONNX embedding scorer without touching the panes — the Retrieve and Scale
	 * responses carry the active scorer name.
	 * @return the lexical scorer binding.
	 */
	@Bean
	@ConditionalOnProperty(name = "builder.scorer", havingValue = "lexical", matchIfMissing = true)
	public ScorerBinding lexicalScorerBinding() {
		return new ScorerBinding(new LexicalScorer(), "lexical");
	}

	@Bean
	@ConditionalOnProperty(name = "builder.scorer", havingValue = "embedding")
	public MiniLmEmbedder miniLmEmbedder(
			@Value("${builder.embedding-model-dir:poc/poc-20-semantic-embedding/models/all-MiniLM-L6-v2}") String modelDir)
			throws IOException {
		return MiniLmEmbedder.load(Path.of(modelDir));
	}

	@Bean
	@ConditionalOnProperty(name = "builder.scorer", havingValue = "embedding")
	public ScorerBinding embeddingScorerBinding(Embedder embedder) {
		return new ScorerBinding(new RealEmbeddingScorer(embedder), "embedding (MiniLM)");
	}

	@Bean
	public RunController.RunFn runFn(AgentPlatform platform, SpecCatalog catalog) {
		return (specName, input) -> new SpecRunner(platform).run(catalog.dir(specName), input, null);
	}

	@Bean
	public AuthorController.CompileFn compileFn(Ai ai, AgentPlatform platform) {
		return (agentName, description) -> {
			AgentCompilationResult result = new NlCompileRunner(ai, platform, LlmOptions.withDefaultLlm())
				.compile(agentName, description);
			return toDraft(result);
		};
	}

	@Bean
	public EvalController.EvalFn evalFn(AgentPlatform platform, SpecCatalog catalog, ModelEndpointConfig endpoint) {
		return (specName, tasks) -> {
			SpecNode node = catalog.get(specName);
			AgentSpec pack = node.pack();
			RefinementRunner runner = new RefinementRunner(platform);
			RefinementRunner.Endpoint ep = new RefinementRunner.Endpoint(endpoint.baseUrl(), endpoint.apiKey(),
					endpoint.defaultLlm());
			return runner.improve(pack, pickStep(pack), tasks, ep);
		};
	}

	@Bean
	public LifecycleController.LiveEvalFn liveEvalFn(AgentPlatform platform, SpecCatalog catalog) {
		return (specName, tasks) -> new LiveEvalRunner(platform).evaluate(catalog.get(specName).pack(), tasks);
	}

	private static AuthorDraft toDraft(AgentCompilationResult result) {
		String goalOutput = (result.getGoal() == null) ? null : result.getGoal().getOutputTypeName();
		List<String> actionOutputs = result.getActions().stream().map(PromptedActionSpec::getOutputTypeName).toList();
		DraftQuality.Assessment quality = DraftQuality.assess(goalOutput, actionOutputs);
		List<ActionInfo> actions = result.getActions()
			.stream()
			.map((a) -> new ActionInfo(a.getName(), List.copyOf(a.getInputTypeNames()), a.getOutputTypeName()))
			.toList();
		List<String> issues = result.getErrors()
			.stream()
			.map((e) -> e.getMessage() + " [" + e.getSource() + "]")
			.toList();
		return new AuthorDraft((result.getGoal() == null) ? null : result.getGoal().getName(), goalOutput,
				result.getGoal() != null && result.getGoal().getExport(), actions, quality.verdict().name(),
				quality.isDegenerate(), quality.reason(), issues);
	}

	private static String pickStep(AgentSpec pack) {
		return pack.steps()
			.stream()
			.filter((s) -> s.prompt() != null && !s.prompt().isBlank())
			.map(ActionStepSpec::name)
			.findFirst()
			.orElseGet(() -> pack.steps().isEmpty() ? null : pack.steps().get(0).name());
	}

}
