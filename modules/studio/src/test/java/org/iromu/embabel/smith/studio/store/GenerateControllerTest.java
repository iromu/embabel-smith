/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.iromu.embabel.smith.builder.blueprint.BlueprintLoader;
import org.iromu.embabel.smith.builder.blueprint.BusinessProcessDiscovery;
import org.iromu.embabel.smith.modelendpoints.ModelEndpointConfig;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Offline tests for the Author-a-Process generation step: the endpoint gate, the
 * no-blueprint guard, the repository-URL source resolving through discovery, and
 * delegation to the seam (including the generation technique).
 */
class GenerateControllerTest {

	private final BlueprintLoader loader = new BlueprintLoader();

	@Test
	void returnsStructuredErrorWhenNoEndpoint() {
		GenerateController controller = new GenerateController((blueprint, technique, model) -> {
			throw new AssertionError("must not generate without an endpoint");
		}, new ModelEndpointConfig("", "", "", ""), loader, new BusinessProcessDiscovery());
		GenerateResponse response = controller
			.generate(new GenerateRequest("a business process", null, null, "single-shot", null));
		assertThat(response.errorCode()).isEqualTo("MODEL_NOT_CONFIGURED");
		assertThat(response.error()).contains("No resolvable model endpoint");
		assertThat(response.pack()).isNull();
	}

	@Test
	void returnsErrorWhenNoBlueprint() {
		GenerateController controller = new GenerateController((blueprint, technique, model) -> {
			throw new AssertionError("must not generate without a blueprint");
		}, configured(), loader, new BusinessProcessDiscovery());
		GenerateResponse response = controller.generate(new GenerateRequest("", null, null, "single-shot", null));
		assertThat(response.error()).contains("No blueprint");
	}

	@Test
	void passesTheRequestedTechniqueToTheSeam() {
		AtomicReference<String> seenTechnique = new AtomicReference<>();
		GenerateController controller = new GenerateController((blueprint, technique, model) -> {
			seenTechnique.set(technique);
			return GenerateResponse.of(pack(), List.of());
		}, configured(), loader, new BusinessProcessDiscovery());
		controller.generate(new GenerateRequest("a business process", null, null, "embabel", null));
		assertThat(seenTechnique.get()).isEqualTo("embabel");
	}

	@Test
	void returnsTheGeneratedPackAndIssuesWhenConfigured() {
		GenerateController controller = new GenerateController(
				(blueprint, technique, model) -> GenerateResponse.of(pack(), List.of("an issue")), configured(), loader,
				new BusinessProcessDiscovery());
		GenerateResponse response = controller
			.generate(new GenerateRequest("a business process", null, null, "single-shot", null));
		assertThat(response.pack()).isNotNull();
		assertThat(response.pack().name()).isEqualTo("sample");
		assertThat(response.issues()).containsExactly("an issue");
		assertThat(response.error()).isNull();
	}

	@Test
	void aRepositoryUrlResolvesThroughDiscoveryToTheSameCorpusTheExtractStepBuilds() {
		BusinessProcessDiscovery discovery = mock(BusinessProcessDiscovery.class);
		when(discovery.load(isNull(), eq("https://example.invalid/repo.git")))
			.thenReturn(new BusinessProcessDiscovery.DiscoverResult("git", "https://example.invalid/repo.git",
					Map.of("process.md", "The intake process.")));
		AtomicReference<String> seenBlueprint = new AtomicReference<>();
		GenerateController controller = new GenerateController((blueprint, technique, model) -> {
			seenBlueprint.set(blueprint);
			return GenerateResponse.of(pack(), List.of());
		}, configured(), loader, discovery);

		GenerateResponse response = controller
			.generate(new GenerateRequest(null, null, "https://example.invalid/repo.git", "single-shot", null));

		assertThat(response.error()).isNull();
		assertThat(seenBlueprint.get()).isEqualTo("--- process.md ---\nThe intake process.");
	}

	private static AgentSpec pack() {
		return new AgentSpec(new AgentSpecManifest("sample", "1.0.0"),
				GoalStepSpec.exportedGoal("sample", "The goal", "Result"),
				List.of(ActionStepSpec.action("do", "Do the thing", List.of("UserInput"), "Result", "Do it")),
				List.of());
	}

	private static ModelEndpointConfig configured() {
		return new ModelEndpointConfig("http://localhost:4000", "key", "gpt", "gpt");
	}

}
