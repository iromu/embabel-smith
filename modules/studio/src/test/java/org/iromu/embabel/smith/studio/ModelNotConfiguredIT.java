/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio;

import org.iromu.embabel.smith.modelendpoints.ModelEndpointConfig;
import org.iromu.embabel.smith.studio.build.BuildController;
import org.iromu.embabel.smith.studio.build.BuildRequest;
import org.iromu.embabel.smith.studio.build.BuildResponse;
import org.iromu.embabel.smith.studio.extract.ExtractController;
import org.iromu.embabel.smith.studio.extract.ExtractRequest;
import org.iromu.embabel.smith.studio.extract.ExtractResponse;
import org.iromu.embabel.smith.studio.run.RunController;
import org.iromu.embabel.smith.studio.run.RunRequest;
import org.iromu.embabel.smith.studio.run.RunResponse;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The studio boots with no model endpoint configured and a model-backed action returns
 * the structured {@code MODEL_NOT_CONFIGURED} rather than crashing
 * ({@code docs/architecture/studio.md}, Degradation without a model). The
 * {@code @Primary} empty endpoint makes the assertion deterministic regardless of the
 * ambient environment; the coherent dummy platform config (matching model + default LLM)
 * lets the Embabel platform boot even when the real endpoint env is absent or set to
 * something else.
 */
@SpringBootTest(properties = { "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=sk-studio-test",
		"OPENAI_CUSTOM_MODELS=studio-test-model", "embabel.models.default-llm=studio-test-model", })
class ModelNotConfiguredIT {

	@Autowired
	RunController runController;

	@Autowired
	BuildController buildController;

	@Autowired
	ExtractController extractController;

	@Test
	void runReportsModelNotConfiguredWhenNoEndpoint() {
		RunResponse response = runController.run(new RunRequest("folder:/tmp", "g", "x", null, null, null, null));
		assertThat(response.errorCode()).isEqualTo("MODEL_NOT_CONFIGURED");
		assertThat(response.error()).contains("No resolvable model endpoint");
		assertThat(response.success()).isFalse();
	}

	@Test
	void buildReportsModelNotConfiguredWhenNoEndpoint() {
		BuildResponse response = buildController
			.build(new BuildRequest("a spec", "folder:/tmp/out", null, null, null, null, null, null, null));
		assertThat(response.errorCode()).isEqualTo("MODEL_NOT_CONFIGURED");
		assertThat(response.status()).isEqualTo("BLOCKED");
	}

	@Test
	void extractReportsModelNotConfiguredWhenNoEndpoint() {
		ExtractResponse response = extractController.extract(new ExtractRequest("/tmp/docs", null, null));
		assertThat(response.errorCode()).isEqualTo("MODEL_NOT_CONFIGURED");
		assertThat(response.description()).isNull();
	}

	@TestConfiguration
	static class NoEndpoint {

		@Bean
		@Primary
		ModelEndpointConfig emptyEndpoint() {
			return new ModelEndpointConfig("", "", "", "");
		}

	}

}
