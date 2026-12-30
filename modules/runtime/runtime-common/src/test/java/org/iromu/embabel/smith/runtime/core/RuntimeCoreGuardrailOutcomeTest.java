/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.embabel.agent.core.Agent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.AgentProcessStatusCode;
import com.embabel.agent.core.Goal;
import com.embabel.agent.core.ProcessOptions;
import com.embabel.agent.core.Usage;
import com.embabel.agent.core.support.InMemoryBlackboard;
import com.embabel.ux.form.Form;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.GuardrailSpec;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * run()'s guardrail wiring against a mocked platform. The doubles are faithful: the
 * outcome conversion reads only the process's status, last result and blackboard, and the
 * platform only deploys the goal agent and starts the process, so every shape a run can
 * end in — delivered, parked, failed — is reachable offline without a model.
 */
class RuntimeCoreGuardrailOutcomeTest {

	private static final String GOAL = "reportGuarded";

	private static final String SECRET = "sk-" + "A".repeat(24);

	private static final String SECRET_REPLY = "Here is the key: " + SECRET;

	private static final String BENIGN_REPLY = "The report is ready.";

	@Nested
	class deliveredRuns {

		@Test
		void aCriticalReplyOnTheDeliveredOutputFailsTheRunWithTheGuardrailMessage() {
			RunOutcome outcome = runWith(completedProcessDelivering(SECRET_REPLY, new InMemoryBlackboard()),
					specWith(List.of(replySecretsCritical())));

			assertThat(outcome.success()).isFalse();
			assertThat(outcome.output()).isNull();
			assertThat(outcome.error()).contains("GuardRail 'secrets'");
		}

		@Test
		void aBenignDeliveredRunIsDelivered() {
			RunOutcome outcome = runWith(completedProcessDelivering(BENIGN_REPLY, new InMemoryBlackboard()),
					specWith(List.of(replySecretsCritical())));

			assertThat(outcome.success()).isTrue();
			assertThat(outcome.output()).isEqualTo(BENIGN_REPLY);
		}

		@Test
		void aTypedObjectViolationOnADeliveredRunFailsTheRun() {
			// The delivery gate opens here: the reply itself is benign, but the
			// converted object bound under the run's declared output carries a secret.
			InMemoryBlackboard blackboard = new InMemoryBlackboard();
			blackboard.bind("reportThing", Map.of("apiKey", SECRET));

			RunOutcome outcome = runWith(completedProcessDelivering(BENIGN_REPLY, blackboard),
					specWith(List.of(typedObjectSecretsCritical())));

			assertThat(outcome.success()).isFalse();
			assertThat(outcome.error()).contains("GuardRail 'secrets'");
		}

	}

	@Nested
	class undeliveredRuns {

		@Test
		void aParkedRunKeepsItsParkOutcomeWhenTheBlackboardHoldsAFlaggedIntermediate() {
			InMemoryBlackboard blackboard = new InMemoryBlackboard();
			blackboard.bind("reportThing", Map.of("apiKey", SECRET));

			RunOutcome outcome = runWith(processInState(AgentProcessStatusCode.WAITING, null, blackboard),
					specWith(List.of(typedObjectSecretsCritical())));

			assertThat(outcome.success()).isFalse();
			assertThat(outcome.error())
				.as("the park message survives: a typed-object detection on a parked run's intermediates "
						+ "must not convert the park into a guardrail failure")
				.contains("parked")
				.contains("WAITING")
				.doesNotContain("GuardRail");
		}

		@Test
		void aFailedRunKeepsItsFailureMessageWhenTheBlackboardHoldsAFlaggedObject() {
			InMemoryBlackboard blackboard = new InMemoryBlackboard();
			blackboard.bind("reportThing", Map.of("apiKey", SECRET));
			AgentProcess process = processInState(AgentProcessStatusCode.FAILED, null, blackboard);
			when(process.getHistory()).thenReturn(List.of());
			when(process.totalUsage()).thenReturn(new Usage(null, null, null));

			RunOutcome outcome = runWith(process, specWith(List.of(typedObjectSecretsCritical())));

			assertThat(outcome.success()).isFalse();
			assertThat(outcome.error())
				.as("the original failure message survives: a guardrail message must not overwrite it")
				.contains("not achieved")
				.doesNotContain("GuardRail");
		}

	}

	@Nested
	class resumedRuns {

		@Test
		void aResumedRunWithNoIngestedSpecIsFailedRatherThanDeliveredUnchecked() {
			// A fresh core knows no ingest, so the resumed process — possibly restored
			// after a restart — has no spec whose guardrails its delivered output can be
			// checked against. The run fails instead of delivering the unchecked output.
			AgentProcess process = parkedProcessDelivering(Map.of("topic", "weather"));
			when(process.getAgent()).thenReturn(agentWith(goal()));
			when(process.getId()).thenReturn("resumed-process-1");

			RunOutcome outcome = new RuntimeCore(mock(AgentPlatform.class)).resume(process, Map.of("mode", "cooling"));

			assertThat(outcome.success()).isFalse();
			assertThat(outcome.output()).isNull();
			assertThat(outcome.error()).contains("no ingested spec").contains("not delivered unchecked");
		}

	}

	// A process parked at a form step that the submission resumed to completion: resume()
	// reads the park's FormAwaitable as the last result, the resumed outcome conversion
	// then reads the delivered converted output.
	private static AgentProcess parkedProcessDelivering(Object delivered) {
		FormAwaitable awaitable = mock(FormAwaitable.class);
		when(awaitable.getId()).thenReturn("awaitable-1");
		when(awaitable.getPayload()).thenReturn(new Form("Approve", List.of(), "form-1"));
		AgentProcess process = mock(AgentProcess.class);
		when(process.getStatus()).thenReturn(AgentProcessStatusCode.COMPLETED);
		when(process.lastResult()).thenReturn(awaitable, delivered);
		return process;
	}

	// The run through a mocked platform: the process the platform starts is the one the
	// test dictates, so the outcome conversion under test is the real one. The ingested
	// source carries no ResolvedSpecSource — run() reads only the specs and the deployed
	// agent, and the source is never consulted on this path.
	private RunOutcome runWith(AgentProcess process, AgentSpec spec) {
		AgentPlatform platform = mock(AgentPlatform.class);
		when(platform.runAgentFrom(any(Agent.class), any(ProcessOptions.class), anyMap())).thenReturn(process);
		RuntimeCore core = new RuntimeCore(platform);
		IngestedSource ingested = new IngestedSource(null, List.of(spec), List.of(), agentWith(goal()));
		return core.run(ingested, GOAL, "carry the task through", null, TrustTier.HIGH);
	}

	private static AgentProcess completedProcessDelivering(Object lastResult, InMemoryBlackboard blackboard) {
		return processInState(AgentProcessStatusCode.COMPLETED, lastResult, blackboard);
	}

	private static AgentProcess processInState(AgentProcessStatusCode status, Object lastResult,
			InMemoryBlackboard blackboard) {
		AgentProcess process = mock(AgentProcess.class);
		when(process.getStatus()).thenReturn(status);
		when(process.lastResult()).thenReturn(lastResult);
		when(process.getBlackboard()).thenReturn(blackboard);
		return process;
	}

	private static AgentSpec specWith(List<GuardrailSpec> agentLevel) {
		GoalStepSpec goal = new GoalStepSpec("goal", GOAL, "A guarded report has been produced", "ReportThing", true);
		return new AgentSpec(new AgentSpecManifest("guarded-spec", "1.0.0"), goal, null, List.of(), List.of(),
				List.of(), agentLevel);
	}

	private static Goal goal() {
		return Goal.createInstance("A guarded report has been produced", String.class, GOAL);
	}

	private static Agent agentWith(Goal goal) {
		return new Agent("guarded-agent", "test", "0.1.0", "The guarded test agent", Set.of(goal), List.of(), Set.of(),
				null);
	}

	private static GuardrailSpec replySecretsCritical() {
		return new GuardrailSpec("deterministic", "reply", "secrets", null, null, null, "CRITICAL");
	}

	private static GuardrailSpec typedObjectSecretsCritical() {
		return new GuardrailSpec("deterministic", "typed-object", "secrets", null, null, null, "CRITICAL");
	}

}
