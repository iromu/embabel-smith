/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.demo;

import java.util.ArrayList;
import java.util.List;

import org.iromu.embabel.smith.admin.client.RunEntry;
import org.iromu.embabel.smith.admin.client.RunStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DemoRunScriptTest {

	private DemoRunScript script;

	@BeforeEach
	void setUp() {
		this.script = new DemoRunScript();
		this.script.start();
	}

	@Nested
	class TheListing {

		@Test
		void theSeededHistoryAndTheRunInFlightHeadTheListing() {
			List<RunEntry> runs = script.listing();

			assertThat(runs).anySatisfy((run) -> {
				assertThat(run.runId()).isEqualTo("run-040");
				assertThat(run.status()).isEqualTo(RunStatus.FAILED);
			});
			assertThat(runs).filteredOn((run) -> run.status() == RunStatus.RUNNING).singleElement().satisfies((run) -> {
				assertThat(run.runId()).isEqualTo("run-042");
				assertThat(run.goal()).isEqualTo(DemoRunScript.GOAL);
			});
		}

		@Test
		void aRecordedRunCarriesItsStepsAndTheRunInFlightCarriesNone() {
			assertThat(script.stepsFor("run-040")).extracting(DemoRunScript.DemoStep::name)
				.containsExactly("loadBrief", "researchContext", "draftOutline");
			assertThat(script.stepsFor("run-040")).anySatisfy((step) -> {
				assertThat(step.name()).isEqualTo("draftOutline");
				assertThat(step.status()).isEqualTo("failed");
				assertThat(step.durationMs()).isEqualTo(3000);
			});
			assertThat(script.stepsFor("run-042")).isEmpty();
		}

	}

	@Nested
	class TheEventStream {

		@Test
		void aHistoryRunReplaysItsPathEndingInItsVerdict() {
			List<String> frames = streamOf("run-040");

			assertThat(frames).isNotEmpty();
			assertThat(frames.getFirst()).contains("AgentProcessCreationEvent");
			assertThat(frames).anySatisfy((frame) -> assertThat(frame).contains("AgentProcessPlanFormulatedEvent"));
			assertThat(frames).anySatisfy((frame) -> assertThat(frame).contains("ActionExecutionResultEvent")
				.contains("\"status\":\"FAILED\""));
			assertThat(frames.getLast()).contains("AgentProcessFailedEvent");
		}

		@Test
		void anUnknownRunStreamsNothing() {
			assertThat(streamOf("run-999")).isEmpty();
			assertThat(script.knows("run-999")).isFalse();
		}

	}

	private List<String> streamOf(String runId) {
		List<String> frames = new ArrayList<>();
		this.script.stream(runId, frames::add);
		return frames;
	}

}
