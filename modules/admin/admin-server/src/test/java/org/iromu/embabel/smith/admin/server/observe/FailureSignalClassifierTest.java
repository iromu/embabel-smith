/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.observe;

import java.time.Instant;

import org.iromu.embabel.smith.admin.client.RunEntry;
import org.iromu.embabel.smith.admin.client.RunStatus;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class FailureSignalClassifierTest {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Nested
	class Refusals {

		@Test
		void aTrustTierRefusalNamesItsTier() {
			RunEntry refused = new RunEntry("run-1", "briefDone", RunStatus.REFUSED, Instant.now(),
					"Run blocked by trust tier: agent specification 'arithmetic' declares tool group(s) [math] that require a "
							+ "higher trust tier (granted: standard). Re-run with the higher tier to allow these steps.");

			RunSignal signal = FailureSignalClassifier.fromRunEntry(refused).orElseThrow();

			assertThat(signal.kind()).isEqualTo(SignalKind.TIER_REFUSAL);
			assertThat(signal.tier()).isEqualTo("standard");
		}

		@Test
		void anUnansweredToolGroupReadsAsItsOwnKind() {
			RunEntry refused = new RunEntry("run-1", "briefDone", RunStatus.REFUSED, Instant.now(),
					"step 'compute' declares [math], registered nothing from [math: no tool group answers the "
							+ "role]; the roles this platform resolves are [search, web, file]");

			RunSignal signal = FailureSignalClassifier.fromRunEntry(refused).orElseThrow();

			assertThat(signal.kind()).isEqualTo(SignalKind.UNREGISTERED_TOOL_GROUP);
			assertThat(signal.tier()).isNull();
		}

		@Test
		void aRefusalIsNeverAFailedStep() {
			RunEntry refused = new RunEntry("run-1", "g", RunStatus.REFUSED, Instant.now(), "anything at all");

			assertThat(FailureSignalClassifier.fromRunEntry(refused).orElseThrow().kind())
				.isNotEqualTo(SignalKind.FAILED_STEP);
		}

	}

	@Nested
	class StreamSignals {

		@Test
		void aFailedActionResultIsAFailedStep() {
			var event = JSON.readTree("""
					{"type":"ActionExecutionResultEvent","action":{"name":"compute"},
					 "actionStatus":{"status":"FAILED"}}""");

			RunSignal signal = FailureSignalClassifier.fromEvent(event).orElseThrow();

			assertThat(signal.kind()).isEqualTo(SignalKind.FAILED_STEP);
			assertThat(signal.detail()).isEqualTo("compute");
		}

		@Test
		void aSucceededActionResultCarriesNoSignal() {
			var event = JSON.readTree("""
					{"type":"ActionExecutionResultEvent","action":{"name":"compute"},
					 "actionStatus":{"status":"SUCCEEDED"}}""");

			assertThat(FailureSignalClassifier.fromEvent(event)).isEmpty();
		}

		@Test
		void aFailedProcessIsARunError() {
			var event = JSON.readTree("""
					{"type":"AgentProcessFailedEvent","processId":"run-1"}""");

			assertThat(FailureSignalClassifier.fromEvent(event).orElseThrow().kind()).isEqualTo(SignalKind.RUN_ERROR);
		}

		@Test
		void anLlmRetryIsAWarning() {
			var event = JSON.readTree("""
					{"type":"LlmRetryEvent","processId":"run-1"}""");

			assertThat(FailureSignalClassifier.fromEvent(event).orElseThrow().kind()).isEqualTo(SignalKind.LLM_WARNING);
		}

		@Test
		void aFailedRunEntryIsARunError() {
			RunEntry failed = new RunEntry("run-1", "g", RunStatus.FAILED, Instant.now(),
					"Goal 'g' run aborted: connection refused");

			assertThat(FailureSignalClassifier.fromRunEntry(failed).orElseThrow().kind())
				.isEqualTo(SignalKind.RUN_ERROR);
		}

	}

}
