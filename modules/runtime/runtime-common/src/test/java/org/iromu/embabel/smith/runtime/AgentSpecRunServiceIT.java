/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.embabel.agent.core.AgentPlatform;
import org.iromu.embabel.smith.runtime.core.LifecycleSidecar;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.runtime.trace.JsonlTraceStore;
import org.iromu.embabel.smith.specformat.model.Presentation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests of the service's result contract: every run attempt emits a trace record,
 * a trace-write failure never changes the run's result but is logged rather than
 * swallowed in silence, and a run carries the presentation its pack declared — a property
 * of the declaration rather than of the outcome, so a failed run carries it too (the
 * success path is covered by the endpoint-gated integration test).
 */
@SpringBootTest(properties = { "OPENAI_CUSTOM_BASE_URL=http://127.0.0.1:9/v1", "OPENAI_CUSTOM_API_KEY=test",
		"OPENAI_CUSTOM_MODELS=test-model", "embabel.models.default-llm=test-model",
		// Fail fast on action failures (ActionQos defaults to 5 attempts with backoff).
		"embabel.agent.platform.action-qos.default.max-attempts=1",
		// A dead endpoint fails every invocation, so the 10-attempt data-binding ladder
		// is pure waiting.
		"embabel.agent.platform.llm-operations.data-binding.max-attempts=1" })
class AgentSpecRunServiceIT {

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

	@Test
	void aTraceWriteFailureIsLoggedRatherThanSwallowedInSilence(@TempDir Path tmp) throws Exception {
		Path badParent = tmp.resolve("badfile");
		Files.createFile(badParent);
		AgentSpecRunService service = new AgentSpecRunService(platform, badParent.resolve("runs.jsonl"));
		String uri = "folder:" + tmp.resolve("does-not-exist");

		Logger logger = (Logger) LoggerFactory.getLogger(AgentSpecRunService.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		try {
			service.run(uri, null, null, null, TrustTier.STANDARD);
		}
		finally {
			logger.detachAppender(appender);
		}

		List<ILoggingEvent> events = appender.list;
		assertThat(events).anySatisfy(event -> {
			assertThat(event.getLevel()).isEqualTo(Level.WARN);
			assertThat(event.getFormattedMessage()).contains("was not written").contains(uri);
			assertThat(event.getThrowableProxy()).isNotNull();
		});
	}

	@Test
	void theResultCarriesTheRunsPacksPresentationDeclaration(@TempDir Path tmp) throws Exception {
		JsonlTraceStore store = new JsonlTraceStore(tmp.resolve("traces/runs.jsonl"));
		AgentSpecRunService service = new AgentSpecRunService(platform, store.file());
		Path library = TestPacks.library(tmp, "brief-producer");

		// The model endpoint is dead, so the run fails — and the declaration rides the
		// result anyway: it is a property of the pack, not of the outcome, and a
		// declaring pack's surface renders its flow for a failed run too. The resolve
		// validates the declaration on the way, so the run also proves the declaration
		// survives validation and ingest through the real source path.
		AgentSpecRunService.RunResult result = service.run("folder:" + library, "briefProduced", "a topic", null,
				TrustTier.STANDARD);

		assertThat(result.success()).isFalse();
		assertThat(result.presentation()).isEqualTo(new Presentation("detail", Map.of()));
	}

	@Test
	void anUndeclaredPacksResultCarriesNoPresentation(@TempDir Path tmp) throws Exception {
		JsonlTraceStore store = new JsonlTraceStore(tmp.resolve("traces/runs.jsonl"));
		AgentSpecRunService service = new AgentSpecRunService(platform, store.file());
		Path library = TestPacks.library(tmp, "extract");

		AgentSpecRunService.RunResult result = service.run("folder:" + library, "briefDone", "a topic", null,
				TrustTier.STANDARD);

		assertThat(result.presentation()).isNull();
	}

}
