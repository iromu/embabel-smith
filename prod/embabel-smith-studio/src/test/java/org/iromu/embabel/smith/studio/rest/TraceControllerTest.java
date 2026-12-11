/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import org.iromu.embabel.smith.common.config.ModelEndpointConfig;
import org.iromu.embabel.smith.common.trace.TraceRecord;
import org.iromu.embabel.smith.runtime.trace.JsonlTraceStore;
import org.iromu.embabel.smith.studio.rest.dto.TraceInfo;
import org.iromu.embabel.smith.studio.storage.StorageContext;
import org.iromu.embabel.smith.studio.storage.StorageSettingsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests for the Traces surface: per-spec window, most-recent-first, limit, step
 * drill-down.
 */
class TraceControllerTest {

	@Test
	void listsTracesMostRecentFirst(@TempDir Path tmp) {
		JsonlTraceStore store = new JsonlTraceStore(tmp.resolve("runs.jsonl"));
		store.append(trace("r1", "summarizer", false));
		store.append(trace("r2", "summarizer", true));
		store.append(trace("r3", "other", true));

		TraceController controller = controller(store, tmp);
		List<TraceInfo> traces = controller.traces("summarizer", 100);
		assertThat(traces).hasSize(2);
		assertThat(traces.get(0).runId()).isEqualTo("r2");
		assertThat(traces.get(1).runId()).isEqualTo("r1");
		assertThat(traces.get(0).success()).isTrue();
		assertThat(traces.get(1).success()).isFalse();
	}

	@Test
	void filtersBySpec(@TempDir Path tmp) {
		JsonlTraceStore store = new JsonlTraceStore(tmp.resolve("runs.jsonl"));
		store.append(trace("r1", "summarizer", true));
		store.append(trace("r2", "other", true));

		TraceController controller = controller(store, tmp);
		assertThat(controller.traces("summarizer", 100)).hasSize(1);
		assertThat(controller.traces("other", 100)).hasSize(1);
		assertThat(controller.traces("none", 100)).isEmpty();
	}

	@Test
	void boundsByLimit(@TempDir Path tmp) {
		JsonlTraceStore store = new JsonlTraceStore(tmp.resolve("runs.jsonl"));
		for (int i = 0; i < 5; i++) {
			store.append(trace("r" + i, "summarizer", true));
		}
		TraceController controller = controller(store, tmp);
		assertThat(controller.traces("summarizer", 2)).hasSize(2);
	}

	@Test
	void carriesStepsAndFailureReasonForDrillDown(@TempDir Path tmp) {
		JsonlTraceStore store = new JsonlTraceStore(tmp.resolve("runs.jsonl"));
		store.append(traceWithSteps("r1", "summarizer", "step failed"));

		TraceController controller = controller(store, tmp);
		TraceInfo info = controller.traces("summarizer", 100).get(0);
		assertThat(info.steps()).hasSize(1);
		assertThat(info.steps().get(0).name()).isEqualTo("summarize");
		assertThat(info.steps().get(0).status()).isEqualTo("failed");
		assertThat(info.error()).isEqualTo("step failed");
	}

	/**
	 * A controller whose trace backend is the given JSONL store (an unbound storage
	 * context) and whose endpoint resolves {@code gpt-test} as its default model.
	 */
	private static TraceController controller(JsonlTraceStore store, Path tmp) {
		return controller(store, tmp,
				ModelEndpointConfig.detect("http://endpoint.test/v1", "sk-test", "gpt-test", "", "", "gpt-test"));
	}

	private static TraceController controller(JsonlTraceStore store, Path tmp, ModelEndpointConfig endpoint) {
		StorageContext ctx = new StorageContext(new StorageSettingsService(tmp), store, null, null, null);
		return new TraceController(ctx, endpoint);
	}

	@Test
	void attributesTheDefaultModelOfAConfiguredEndpoint(@TempDir Path tmp) {
		JsonlTraceStore store = new JsonlTraceStore(tmp.resolve("runs.jsonl"));
		store.append(trace("r1", "summarizer", true));

		TraceController controller = controller(store, tmp);
		assertThat(controller.traces("summarizer", 100).get(0).model()).isEqualTo("gpt-test");
	}

	@Test
	void reportsNoModelWhenNoEndpointIsConfigured(@TempDir Path tmp) {
		JsonlTraceStore store = new JsonlTraceStore(tmp.resolve("runs.jsonl"));
		store.append(trace("r1", "summarizer", true));

		TraceController controller = controller(store, tmp, ModelEndpointConfig.detect("", "", "", "", "", "gpt-test"));
		assertThat(controller.traces("summarizer", 100).get(0).model()).isNull();
	}

	@Test
	void reportsNoModelWhenTheConfiguredEndpointNamesNone(@TempDir Path tmp) {
		JsonlTraceStore store = new JsonlTraceStore(tmp.resolve("runs.jsonl"));
		store.append(trace("r1", "summarizer", true));

		// An OpenAI-compatible endpoint is configured without EMBABEL_MODELS_DEFAULT_LLM,
		// so no model name can be attributed to the run.
		TraceController controller = controller(store, tmp,
				ModelEndpointConfig.detect("http://endpoint.test/v1", "sk-test", "gpt-test", "", "", " "));
		assertThat(controller.traces("summarizer", 100).get(0).model()).isNull();
	}

	private static TraceRecord trace(String runId, String spec, boolean success) {
		return new TraceRecord(runId, Instant.now(), new TraceRecord.SourceRef("folder:/tmp", null, null),
				new TraceRecord.PackRef(spec, "hash"), spec, "input", "GOAP", "STANDARD", List.of(), success,
				success ? null : "failed", success ? "ok" : null);
	}

	private static TraceRecord traceWithSteps(String runId, String spec, String error) {
		return new TraceRecord(runId, Instant.now(), new TraceRecord.SourceRef("folder:/tmp", null, null),
				new TraceRecord.PackRef(spec, "hash"), spec, "input", "GOAP", "STANDARD",
				List.of(new TraceRecord.StepRecord("summarize", "failed", 12, "no output")), false, error, null);
	}

}
