/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.improve;

import java.util.List;

import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleState;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DetectorTest {

	private final Detector detector = new Detector();

	@Test
	void failedRunQueues() {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		LifecycleMetadata sidecar = TestFixtures.sidecar(spec, 1.0, LifecycleState.ACTIVE);
		List<TraceRecord> window = List.of(TestFixtures.failedTrace("r1", "extract", "input",
				TestFixtures.step("s1", "completed", "ok"), TestFixtures.step("s2", "failed", "bad")));

		Detector.Result result = detector.detect("extract", spec, sidecar, window);

		assertThat(result.queued()).isTrue();
		assertThat(result.reasons()).contains("failed runs");
		assertThat(result.failureTraces()).hasSize(1);
	}

	@Test
	void tierBlockDoesNotQueue() {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		LifecycleMetadata sidecar = TestFixtures.sidecar(spec, 1.0, LifecycleState.ACTIVE);
		List<TraceRecord> window = List.of(TestFixtures.tierBlockTrace("r1", "extract", "input"));

		Detector.Result result = detector.detect("extract", spec, sidecar, window);

		assertThat(result.queued()).isFalse();
		assertThat(result.reasons()).isEmpty();
		assertThat(result.failureTraces()).isEmpty();
	}

	@Test
	void lifecycleBlockDoesNotQueue() {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		LifecycleMetadata sidecar = TestFixtures.sidecar(spec, 1.0, LifecycleState.ACTIVE);
		List<TraceRecord> window = List.of(TestFixtures.lifecycleBlockTrace("r1", "extract", "input"));

		Detector.Result result = detector.detect("extract", spec, sidecar, window);

		assertThat(result.queued()).isFalse();
		assertThat(result.reasons()).isEmpty();
		assertThat(result.failureTraces()).isEmpty();
	}

	@Test
	void theLifecyclePrefixMatchesWhatTheRuntimeThrows() {
		// The two modules match a message prefix rather than share a type, so the string
		// is a contract. The runtime half of it — that LifecycleBlockedException's own
		// prefix is this same literal — is pinned by RuntimeCoreIT, because the builder
		// has no dependency on the runtime to check it against from here.
		String message = Detector.LIFECYCLE_BLOCK_PREFIX
				+ ": goal 'briefDone' is exported only by the retired agent specification 'extract', which was not deployed.";

		assertThat(message).startsWith(Detector.LIFECYCLE_BLOCK_PREFIX);
		assertThat(Detector.isLifecycleBlock(TestFixtures.lifecycleBlockTrace("r1", "extract", "input"))).isTrue();
	}

	@Test
	void contentDriftQueues() {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		// A sidecar that records a different content hash than the current spec (drift).
		LifecycleMetadata drifted = new LifecycleMetadata("some-other-hash", 1.0, LifecycleState.ACTIVE, "t");

		Detector.Result result = detector.detect("extract", spec, drifted, List.of());

		assertThat(result.queued()).isTrue();
		assertThat(result.reasons()).contains("content drift");
	}

	@Test
	void cleanWindowDoesNotQueue() {
		AgentSpec spec = TestFixtures.spec("extract", "s1", "s2");
		LifecycleMetadata sidecar = TestFixtures.sidecar(spec, 1.0, LifecycleState.ACTIVE);
		List<TraceRecord> window = List.of(TestFixtures.okTrace("r1", "extract", "input",
				TestFixtures.step("s1", "completed", "ok"), TestFixtures.step("s2", "completed", "ok")));

		Detector.Result result = detector.detect("extract", spec, sidecar, window);

		assertThat(result.queued()).isFalse();
		assertThat(result.reasons()).isEmpty();
	}

	@Test
	void reevalBelowBaselineQueues() {
		AgentSpec spec = TestFixtures.spec("extract", "s1");
		LifecycleMetadata sidecar = TestFixtures.sidecar(spec, 0.9, LifecycleState.ACTIVE);

		Detector.Result result = detector.detect("extract", spec, sidecar, List.of(), name -> 0.5);

		assertThat(result.queued()).isTrue();
		assertThat(result.reasons()).contains("below baseline");
	}

}
