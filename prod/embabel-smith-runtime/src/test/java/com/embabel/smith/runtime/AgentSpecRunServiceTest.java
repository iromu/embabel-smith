/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime;

import com.embabel.agent.core.AgentPlatform;
import com.embabel.smith.runtime.core.LifecycleSidecar;
import com.embabel.smith.runtime.core.TrustTier;
import com.embabel.smith.runtime.trace.JsonlTraceStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests of the service's trace contract: every run attempt emits a trace record,
 * and a trace-write failure never changes the run's result (the success path is covered
 * by the endpoint-gated integration test).
 */
@SpringBootTest(properties = { "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=test",
		"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
		// Fail fast on action failures (ActionQos defaults to 5 attempts with backoff).
		"embabel.agent.platform.action-qos.default.max-attempts=1" })
class AgentSpecRunServiceTest {

	@Autowired
	private AgentPlatform platform;

	@Test
	void aSourceResolutionFailureEmitsATraceRecord(@TempDir Path tmp) throws Exception {
		JsonlTraceStore store = new JsonlTraceStore(tmp.resolve("traces/runs.jsonl"));
		AgentSpecRunService service = new AgentSpecRunService(platform, store.file());
		String uri = "folder:" + tmp.resolve("does-not-exist");

		AgentSpecRunService.RunResult result = service.run(uri, null, null, null, TrustTier.STANDARD);

		assertThat(result.success()).isFalse();
		assertThat(result.error()).isNotBlank();
		assertThat(store.read().records()).satisfiesExactly(record -> {
			assertThat(record.success()).isFalse();
			assertThat(record.pack()).isNull();
			assertThat(record.steps()).isEmpty();
			assertThat(record.source().uri()).isEqualTo(uri);
		});
	}

	@Test
	void anIngestFailureEmitsATraceRecord(@TempDir Path tmp) throws Exception {
		JsonlTraceStore store = new JsonlTraceStore(tmp.resolve("traces/runs.jsonl"));
		AgentSpecRunService service = new AgentSpecRunService(platform, store.file());
		Path library = TestPacks.library(tmp, "dup-a", "dup-b");

		AgentSpecRunService.RunResult result = service.run("folder:" + library, null, null, null, TrustTier.STANDARD);

		assertThat(result.success()).isFalse();
		assertThat(result.error()).contains("duplicate goal name");
		assertThat(store.read().records()).satisfiesExactly(record -> {
			assertThat(record.success()).isFalse();
			assertThat(record.pack()).isNull();
			assertThat(record.steps()).isEmpty();
		});
	}

	@Test
	void aLifecycleBlockIsAFailedRunThatStillEmitsATraceRecord(@TempDir Path tmp) throws Exception {
		JsonlTraceStore store = new JsonlTraceStore(tmp.resolve("traces/runs.jsonl"));
		AgentSpecRunService service = new AgentSpecRunService(platform, store.file());
		Path library = TestPacks.library(tmp, "extract", "explain");
		Files.writeString(library.resolve("explain").resolve(LifecycleSidecar.FILE_NAME), "state: RETIRED\n");

		AgentSpecRunService.RunResult result = service.run("folder:" + library, "explainDone", "input", null,
				TrustTier.STANDARD);

		assertThat(result.success()).isFalse();
		assertThat(result.error()).startsWith("Run blocked by lifecycle state").contains("explain");
		// The never-executed-run shape: no steps, no pack, the reason in error
		// (docs/architecture/runtime.md §Traces).
		assertThat(store.read().records()).satisfiesExactly(record -> {
			assertThat(record.success()).isFalse();
			assertThat(record.pack()).isNull();
			assertThat(record.steps()).isEmpty();
			assertThat(record.error()).startsWith("Run blocked by lifecycle state");
		});
	}

	@Test
	void aTraceWriteFailureDoesNotChangeTheOutcome(@TempDir Path tmp) throws Exception {
		// A regular file where the trace's parent directory should be makes the write
		// fail.
		Path badParent = tmp.resolve("badfile");
		Files.createFile(badParent);
		Path traceFile = badParent.resolve("runs.jsonl");
		AgentSpecRunService service = new AgentSpecRunService(platform, traceFile);
		String uri = "folder:" + tmp.resolve("does-not-exist");

		AgentSpecRunService.RunResult result = service.run(uri, null, null, null, TrustTier.STANDARD);

		assertThat(result.success()).isFalse();
		assertThat(result.error()).contains("does not exist");
		assertThat(result.trace()).isNull();
	}

}
