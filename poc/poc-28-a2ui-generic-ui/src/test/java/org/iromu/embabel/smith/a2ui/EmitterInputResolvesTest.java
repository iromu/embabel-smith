/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.time.Instant;
import java.util.List;

import org.iromu.embabel.smith.common.trace.TraceRecord;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The module's one Java dependency is embabel-smith-common, and the emitter's input is a
 * TraceRecord. This proves the dependency resolves and the record the emitter will
 * consume is reachable without a Spring Boot dependency anywhere on the classpath.
 */
class EmitterInputResolvesTest {

	@Test
	void theTraceRecordTheEmitterConsumesIsOnTheClasspath() {
		var record = new TraceRecord("run-1", Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs/explainer", null, null),
				new TraceRecord.PackRef("explainer", "hash-1"), "explainerComplete", "input", "GOAP", "standard",
				List.of(new TraceRecord.StepRecord("backgroundMessage", "completed", 120L, "done")), true, null,
				"output");
		assertThat(record.pack().name()).isEqualTo("explainer");
		assertThat(record.steps()).hasSize(1);
	}

}
