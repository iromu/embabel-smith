/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tui;

import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.runtime.trace.JsonlTraceStore;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class TuiRunExecutorTest {

	@Nested
	class WhenTheRunServiceIsAStub {

		@Test
		void aSubmittedRunCompletesWithTheServiceAnswer() throws Exception {
			var captured = new AtomicReference<String>();
			var service = stubRunService(captured, new AgentSpecRunService.RunResult(true, "the answer", null, null));

			try (var executor = new TuiRunExecutor(service)) {
				var result = executor.submit("folder:stub-source", "someGoal", "some input", TrustTier.HIGH)
					.get(10, TimeUnit.SECONDS);

				assertThat(result.output()).isEqualTo("the answer");
				assertThat(captured.get()).isEqualTo("folder:stub-source");
			}
		}

	}

	@Nested
	class WhenTheRunServiceIsReal {

		@Test
		void aRunAppendsItsTraceRecordToTheStore(@TempDir Path tmp) throws Exception {
			var store = new JsonlTraceStore(tmp.resolve("traces/runs.jsonl"));
			var service = new AgentSpecRunService(null, store.file());
			var source = "folder:" + tmp.resolve("does-not-exist");

			try (var executor = new TuiRunExecutor(service)) {
				var result = executor.submit(source, null, null, TrustTier.STANDARD).get(10, TimeUnit.SECONDS);

				// Even a run that failed before reaching a model is traced.
				assertThat(result.success()).isFalse();
				assertThat(store.read().records()).satisfiesExactly((record) -> {
					assertThat(record.success()).isFalse();
					assertThat(record.source().uri()).isEqualTo(source);
				});
			}
		}

	}

	// The null platform is never touched: the stub overrides the one method the executor
	// calls.
	private static AgentSpecRunService stubRunService(AtomicReference<String> captured,
			AgentSpecRunService.RunResult result) {
		return new AgentSpecRunService(null) {
			@Override
			public RunResult run(String sourceUri, String goal, String input, String plannerOverride, TrustTier tier) {
				captured.set(sourceUri);
				return result;
			}
		};
	}

}
