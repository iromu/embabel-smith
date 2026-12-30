/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.run;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.iromu.embabel.smith.modelendpoints.ModelEndpointConfig;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests for the Run pane: the endpoint gate, the source guard, and delegation to
 * the seam.
 */
class RunControllerTest {

	@Test
	void returnsStructuredErrorWhenNoEndpoint() {
		RunController controller = new RunController((src, goal, input, planner, tier, model, role) -> {
			throw new AssertionError("must not run without an endpoint");
		}, new ModelEndpointConfig("", "", "", ""));
		RunResponse response = controller.run(new RunRequest("folder:/tmp", "goal", "input", null, null, null, null));
		assertThat(response.errorCode()).isEqualTo("MODEL_NOT_CONFIGURED");
		assertThat(response.error()).contains("No resolvable model endpoint");
		assertThat(response.success()).isFalse();
	}

	@Test
	void returnsErrorWhenNoSource() {
		RunController controller = new RunController((src, goal, input, planner, tier, model, role) -> {
			throw new AssertionError("must not run without a source");
		}, configured());
		RunResponse response = controller.run(new RunRequest("", "goal", "input", null, null, null, null));
		assertThat(response.error()).contains("No source");
		assertThat(response.errorCode()).isNull();
	}

	@Test
	void runsAndReturnsOutputWhenConfigured() {
		AtomicReference<TrustTier> seenTier = new AtomicReference<>();
		AtomicReference<String> seenPlanner = new AtomicReference<>();
		AtomicReference<String> seenRole = new AtomicReference<>();
		RunController controller = new RunController((src, goal, input, planner, tier, model, role) -> {
			seenTier.set(tier);
			seenPlanner.set(planner);
			seenRole.set(role);
			return new AgentSpecRunService.RunResult(true, "the output", null, trace("run-1"));
		}, configured());
		RunResponse response = controller
			.run(new RunRequest("folder:/tmp", "goal", "input", "utility", "HIGH", null, "reasoning"));
		assertThat(response.success()).isTrue();
		assertThat(response.output()).isEqualTo("the output");
		assertThat(response.runId()).isEqualTo("run-1");
		assertThat(seenTier.get()).isEqualTo(TrustTier.HIGH);
		assertThat(seenPlanner.get()).isEqualTo("utility");
		assertThat(seenRole.get()).isEqualTo("reasoning");
	}

	@Test
	void refusesAnUnspecifiedTier() {
		RunController controller = new RunController((src, goal, input, planner, tier, model, role) -> {
			throw new AssertionError("must not run without a named tier");
		}, configured());
		RunResponse response = controller.run(new RunRequest("folder:/tmp", "goal", "input", null, null, null, null));
		assertThat(response.error()).contains("No trust tier");
		assertThat(response.success()).isFalse();
	}

	@Test
	void refusesAnUnknownTier() {
		RunController controller = new RunController((src, goal, input, planner, tier, model, role) -> {
			throw new AssertionError("must not run against an unknown tier");
		}, configured());
		RunResponse response = controller
			.run(new RunRequest("folder:/tmp", "goal", "input", null, "mediim", null, null));
		assertThat(response.error()).contains("Unknown trust tier 'mediim'");
		assertThat(response.error()).contains("STANDARD");
		assertThat(response.success()).isFalse();
	}

	@Test
	void returnsFailureWhenRunFails() {
		RunController controller = new RunController((src, goal, input, planner, tier, model,
				role) -> new AgentSpecRunService.RunResult(false, null, "goal not achieved", trace("run-3")),
				configured());
		RunResponse response = controller.run(new RunRequest("folder:/tmp", "goal", "input", null, "HIGH", null, null));
		assertThat(response.success()).isFalse();
		assertThat(response.error()).isEqualTo("goal not achieved");
		assertThat(response.runId()).isEqualTo("run-3");
	}

	private static ModelEndpointConfig configured() {
		return new ModelEndpointConfig("http://localhost:4000", "key", "gpt", "gpt");
	}

	private static TraceRecord trace(String runId) {
		return new TraceRecord(runId, Instant.now(), null, null, "goal", "input", "GOAP", "STANDARD", List.of(), true,
				null, "ok");
	}

}
