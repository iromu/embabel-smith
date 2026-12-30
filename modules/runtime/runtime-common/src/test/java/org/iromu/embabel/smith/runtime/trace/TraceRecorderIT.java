/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.trace;

import java.nio.file.Path;

import com.embabel.agent.core.AgentPlatform;
import org.iromu.embabel.smith.runtime.TestSpecs;
import org.iromu.embabel.smith.runtime.core.IngestedSource;
import org.iromu.embabel.smith.runtime.core.RunOutcome;
import org.iromu.embabel.smith.runtime.core.RuntimeCore;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests of the recorder's failure paths (the success path with per-step capture
 * is covered by the endpoint-gated integration test).
 */
@SpringBootTest(properties = { "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=test",
		"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
		// Fail fast on action failures (ActionQos defaults to 5 attempts with backoff).
		"embabel.agent.platform.action-qos.default.max-attempts=1",
		// A dead endpoint fails every invocation, so the 10-attempt data-binding ladder
		// is pure waiting.
		"embabel.agent.platform.llm-operations.data-binding.max-attempts=1" })
class TraceRecorderIT {

	@Autowired
	private AgentPlatform platform;

	@Test
	void recordsAFailedRunWithUnmetPreconditions(@TempDir Path tmp) throws Exception {
		JsonlTraceStore store = new JsonlTraceStore(tmp.resolve("traces/runs.jsonl"));
		TraceRecorder recorder = new TraceRecorder(store);
		RuntimeCore core = new RuntimeCore(platform);
		ResolvedSpecSource resolved = TestSpecs.resolve(TestSpecs.library(tmp, "unreachable"));
		IngestedSource ingested = core.ingest(resolved);
		RunOutcome outcome = core.run(ingested, "ghostDone", "any input", null, TrustTier.STANDARD);

		TraceRecord record = recorder.record(ingested, "ghostDone", "any input", TrustTier.STANDARD, outcome);

		assertThat(record.success()).isFalse();
		assertThat(record.error()).contains("unmet precondition");
		assertThat(record.outputExcerpt()).isNull();
		assertThat(record.steps()).isEmpty();
		assertThat(record.goal()).isEqualTo("ghostDone");
		assertThat(record.input()).isEqualTo("any input");
		assertThat(record.planner()).isEqualTo("GOAP");
		assertThat(record.trustTier()).isEqualTo("standard");
		assertThat(record.spec().name()).isEqualTo("unreachable");
		assertThat(record.source().uri()).startsWith("folder:");
		assertThat(record.source().ref()).isNull();
		assertThat(record.runId()).isNotBlank();
		assertThat(store.read().records()).containsExactly(record);
	}

	@Test
	void recordsAFailedRunThatExecutedAnAction(@TempDir Path tmp) throws Exception {
		JsonlTraceStore store = new JsonlTraceStore(tmp.resolve("traces/runs.jsonl"));
		TraceRecorder recorder = new TraceRecorder(store);
		RuntimeCore core = new RuntimeCore(platform);
		IngestedSource ingested = core.ingest(TestSpecs.resolve(TestSpecs.library(tmp, "brief-producer")));

		// The goal is reachable, so the planner runs makeBrief — and the unreachable
		// endpoint fails it, the shape a live run has when an action dies after
		// executing.
		RunOutcome outcome = core.run(ingested, "briefProduced", "any input", null, TrustTier.STANDARD);
		assertThat(outcome.success()).isFalse();

		TraceRecord record = recorder.record(ingested, "briefProduced", "any input", TrustTier.STANDARD, outcome);

		assertThat(record.success()).isFalse();
		assertThat(store.read().records()).containsExactly(record);
	}

	@Test
	void recordsATierBlockedRunWithoutAProcess(@TempDir Path tmp) throws Exception {
		JsonlTraceStore store = new JsonlTraceStore(tmp.resolve("traces/runs.jsonl"));
		TraceRecorder recorder = new TraceRecorder(store);
		RuntimeCore core = new RuntimeCore(platform);
		IngestedSource ingested = core.ingest(TestSpecs.resolve(TestSpecs.library(tmp, "shell")));

		// The service converts the tier-block exception into a failed outcome before
		// recording.
		RunOutcome outcome = RunOutcome
			.failed("Run blocked by trust tier: agent specification 'shell' declares tool group(s) [shell] "
					+ "that require a higher trust tier (granted: standard)");
		TraceRecord record = recorder.record(ingested, "cliDone", "ls", TrustTier.STANDARD, outcome);

		assertThat(record.success()).isFalse();
		assertThat(record.error()).contains("blocked by trust tier");
		assertThat(record.steps()).isEmpty();
		assertThat(record.planner()).isNull();
		assertThat(record.spec().name()).isEqualTo("shell");
		assertThat(store.read().records()).containsExactly(record);
	}

	@Test
	void recordsAGoalNotFoundRunWithoutASpec(@TempDir Path tmp) throws Exception {
		JsonlTraceStore store = new JsonlTraceStore(tmp.resolve("traces/runs.jsonl"));
		TraceRecorder recorder = new TraceRecorder(store);
		RuntimeCore core = new RuntimeCore(platform);
		IngestedSource ingested = core.ingest(TestSpecs.resolve(TestSpecs.library(tmp, "extract")));

		TraceRecord record = recorder.record(ingested, "nope", "input", TrustTier.STANDARD,
				RunOutcome.failed("No goal named 'nope' is exported by the source. Available goals: [briefDone]"));

		assertThat(record.success()).isFalse();
		assertThat(record.goal()).isEqualTo("nope");
		assertThat(record.spec()).isNull();
		assertThat(record.steps()).isEmpty();
	}

	@Test
	void excerptsAreTruncatedToTheConfiguredLimit() {
		assertThat(TraceRecorder.truncate("short", 500)).isEqualTo("short");
		assertThat(TraceRecorder.truncate(null, 500)).isNull();
		String longValue = "a".repeat(TraceRecorder.DEFAULT_EXCERPT_LIMIT + 100);
		assertThat(TraceRecorder.truncate(longValue, TraceRecorder.DEFAULT_EXCERPT_LIMIT))
			.hasSize(TraceRecorder.DEFAULT_EXCERPT_LIMIT);
	}

}
