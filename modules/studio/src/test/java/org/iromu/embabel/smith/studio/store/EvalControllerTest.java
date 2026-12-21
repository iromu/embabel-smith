/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.store;

import java.nio.file.Path;
import java.util.List;
import org.iromu.embabel.smith.studio.rest.RestTestFixtures;
import org.iromu.embabel.smith.studio.source.SourceService;

import org.iromu.embabel.smith.builder.eval.RefinementOutcome;
import org.iromu.embabel.smith.modelendpoints.ModelEndpointConfig;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests for the Eval pane: the endpoint gate, delegation to the seam, and the
 * source read.
 */
class EvalControllerTest {

	@Test
	void returnsStructuredErrorWhenNoEndpoint() {
		EvalController controller = new EvalController((pack, tasks, model) -> {
			throw new AssertionError("must not evaluate without an endpoint");
		}, new SourceService(new EmbabelSmithProperties(null, null, null, null, null), ""),
				new ModelEndpointConfig("", "", "", ""));
		EvalResponse response = controller.eval(new EvalRequest("folder:/tmp", "spec", null, null));
		assertThat(response.errorCode()).isEqualTo("MODEL_NOT_CONFIGURED");
		assertThat(response.error()).contains("No resolvable model endpoint");
	}

	@Test
	void returnsErrorWhenNoSourceOrSpec() {
		EvalController controller = new EvalController((pack, tasks, model) -> {
			throw new AssertionError("must not evaluate without a source/spec");
		}, new SourceService(new EmbabelSmithProperties(null, null, null, null, null), ""), configured());
		EvalResponse response = controller.eval(new EvalRequest("", "", null, null));
		assertThat(response.error()).contains("No source or spec");
	}

	@Test
	void evaluatesPackFromSourceWhenConfigured(@TempDir Path tmp) {
		RestTestFixtures.writePack(tmp, RestTestFixtures.pack("summarizer", "summarize"));
		SourceService sourceService = new SourceService(
				new EmbabelSmithProperties(List.of("folder:" + tmp), null, null, null, null), "");
		EvalController controller = new EvalController(
				(pack, tasks, model) -> new RefinementOutcome(pack, 0.5, 1, List.of("task1"), false), sourceService,
				configured());
		EvalResponse response = controller.eval(new EvalRequest("folder:" + tmp, "summarizer", null, null));
		assertThat(response.spec()).isEqualTo("summarizer");
		assertThat(response.score()).isEqualTo(0.5);
		assertThat(response.refinementCount()).isEqualTo(1);
		assertThat(response.failingTasks()).contains("task1");
		assertThat(response.passed()).isFalse();
	}

	@Test
	void returnsErrorForUnknownSpec(@TempDir Path tmp) {
		SourceService sourceService = new SourceService(
				new EmbabelSmithProperties(List.of("folder:" + tmp), null, null, null, null), "");
		EvalController controller = new EvalController((pack, tasks, model) -> {
			throw new AssertionError("must not evaluate an unknown spec");
		}, sourceService, configured());
		EvalResponse response = controller.eval(new EvalRequest("folder:" + tmp, "nope", null, null));
		assertThat(response.error()).contains("not found");
	}

	private static ModelEndpointConfig configured() {
		return new ModelEndpointConfig("http://localhost:4000", "key", "gpt", "gpt");
	}

}
