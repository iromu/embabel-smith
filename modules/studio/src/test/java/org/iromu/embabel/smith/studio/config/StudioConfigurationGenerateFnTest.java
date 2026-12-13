/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.config;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.iromu.embabel.smith.builder.core.AgentSpecGenerator;
import org.iromu.embabel.smith.builder.core.CompiledDraft;
import org.iromu.embabel.smith.builder.core.GenerationTechnique;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.studio.store.GenerateController;
import org.iromu.embabel.smith.studio.store.GenerateResponse;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests for the workspace's generate step now that it delegates to the builder's
 * engine: the technique selects the builder generator, an unrecognized technique means
 * the single-shot default, and a generator failure is reported as a structured failure.
 */
class StudioConfigurationGenerateFnTest {

	@Test
	void theSingleShotTechniqueUsesTheBuilderSingleShotGenerator() {
		AtomicReference<String> used = new AtomicReference<>();
		GenerateController.GenerateFn fn = StudioConfiguration.generateFn(generators(used));

		GenerateResponse response = fn.generate("a business process", "single-shot", null);

		assertThat(used.get()).isEqualTo("single-shot");
		assertThat(response.pack().name()).isEqualTo("from-single-shot");
		assertThat(response.error()).isNull();
	}

	@Test
	void theEmbabelTechniqueUsesTheBuilderEmbabelGenerator() {
		AtomicReference<String> used = new AtomicReference<>();
		GenerateController.GenerateFn fn = StudioConfiguration.generateFn(generators(used));

		GenerateResponse response = fn.generate("a business process", "embabel", null);

		assertThat(used.get()).isEqualTo("embabel");
		assertThat(response.pack().name()).isEqualTo("from-embabel");
	}

	@Test
	void anUnsetOrUnknownTechniqueMeansTheSingleShotDefault() {
		AtomicReference<String> used = new AtomicReference<>();
		GenerateController.GenerateFn fn = StudioConfiguration.generateFn(generators(used));

		fn.generate("a business process", null, null);
		assertThat(used.get()).isEqualTo("single-shot");

		fn.generate("a business process", "something-else", null);
		assertThat(used.get()).isEqualTo("single-shot");
	}

	@Test
	void theChosenModelReachesTheBuilderGenerator() {
		AtomicReference<String> used = new AtomicReference<>();
		AtomicReference<String> seenModel = new AtomicReference<>("unset");
		GenerateController.GenerateFn fn = StudioConfiguration.generateFn(generators(used, seenModel));

		fn.generate("a business process", "single-shot", "claude-sonnet-4-6");

		assertThat(seenModel.get()).isEqualTo("claude-sonnet-4-6");
	}

	@Test
	void aGeneratorFailureIsReportedAsAFailure() {
		AgentSpecGenerator failing = (description) -> {
			throw new IllegalStateException("endpoint unreachable");
		};
		GenerateController.GenerateFn fn = StudioConfiguration
			.generateFn(Map.of(GenerationTechnique.SINGLE_SHOT, failing, GenerationTechnique.EMBABEL, failing));

		GenerateResponse response = fn.generate("a business process", "single-shot", null);

		assertThat(response.error()).contains("Generation failed").contains("endpoint unreachable");
		assertThat(response.pack()).isNull();
	}

	private static Map<GenerationTechnique, AgentSpecGenerator> generators(AtomicReference<String> used) {
		return generators(used, new AtomicReference<>());
	}

	private static Map<GenerationTechnique, AgentSpecGenerator> generators(AtomicReference<String> used,
			AtomicReference<String> seenModel) {
		return Map.of(GenerationTechnique.SINGLE_SHOT,
				draftGenerator("single-shot", "from-single-shot", used, seenModel), GenerationTechnique.EMBABEL,
				draftGenerator("embabel", "from-embabel", used, seenModel));
	}

	private static AgentSpecGenerator draftGenerator(String technique, String name, AtomicReference<String> used,
			AtomicReference<String> seenModel) {
		return new AgentSpecGenerator() {

			@Override
			public CompiledDraft generate(String description) {
				return generate(description, null);
			}

			@Override
			public CompiledDraft generate(String description, String model) {
				used.set(technique);
				seenModel.set(model);
				AgentSpec pack = new AgentSpec(new AgentSpecManifest(name, "1.0.0"),
						GoalStepSpec.exportedGoal(name, "The goal", "BackgroundMessage"),
						List.of(ActionStepSpec.action("say", "Say it", List.of("UserInput"), "BackgroundMessage",
								"Repeat: {{userInput.content}}")),
						List.of());
				return new CompiledDraft(name, pack, List.of());
			}
		};
	}

}
