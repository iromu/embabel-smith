/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.copilotkit;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import com.embabel.agent.api.event.ActionExecutionResultEvent;
import com.embabel.agent.api.event.ActionExecutionStartEvent;
import com.embabel.agent.api.event.AgentProcessEvent;
import com.embabel.agent.api.event.LlmRequestEvent;
import com.embabel.agent.api.event.ProgressUpdateEvent;
import com.embabel.agent.core.Action;
import com.embabel.agent.core.ActionStatus;
import com.embabel.agent.core.ActionStatusCode;
import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.support.LlmInteraction;
import com.embabel.common.ai.model.LlmMetadata;
import org.iromu.embabel.smith.runtime.streaming.TokenDeltaRegistry;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// The lines the surface renders live: one per notable event, in arrival order, and nothing
// for the bookkeeping the run's own result already reports. With the registry present, the
// run's reply draft travels in the same snapshots — typed as the tokens arrive, cleared per
// model call, and unregistered when the run detaches.
class RunProgressEventsTest {

	private final AgentProcess process = mock(AgentProcess.class);

	@Nested
	class anActionRunning {

		@Test
		void oneSnapshotPerNotableEventCarryingEveryLineSoFar() {
			var snapshots = new ArrayList<List<String>>();
			var listener = new RunProgressEvents(null, (lines, draft) -> snapshots.add(lines));
			var action = actionNamed("writeBrief");
			listener.onProcessEvent(new ActionExecutionStartEvent(process, action));
			listener.onProcessEvent(new ActionExecutionResultEvent(process, action,
					new ActionStatus(Duration.ofSeconds(3), ActionStatusCode.SUCCEEDED), Duration.ofSeconds(3)));
			listener.onProcessEvent(new ProgressUpdateEvent(process, "scanning", 2, 5));
			assertThat(snapshots).hasSize(3);
			assertThat(snapshots.get(2)).containsExactly("▸ writeBrief", "✓ writeBrief — 3.0s", "scanning 2/5");
		}

	}

	@Nested
	class anActionFailing {

		@Test
		void readsAsAFailedLine() {
			var snapshots = new ArrayList<List<String>>();
			var listener = new RunProgressEvents(null, (lines, draft) -> snapshots.add(lines));
			var action = actionNamed("writeBrief");
			listener.onProcessEvent(new ActionExecutionResultEvent(process, action,
					new ActionStatus(Duration.ofSeconds(1), ActionStatusCode.FAILED), Duration.ofMillis(1200)));
			assertThat(snapshots.get(0)).containsExactly("✗ writeBrief — 1.2s");
		}

	}

	@Nested
	class anEventTheSurfaceDoesNotShow {

		@Test
		void neverReachesTheSink() {
			var snapshots = new ArrayList<List<String>>();
			var listener = new RunProgressEvents(null, (lines, draft) -> snapshots.add(lines));
			listener.onProcessEvent(mock(AgentProcessEvent.class));
			assertThat(snapshots).isEmpty();
		}

	}

	@Nested
	class aPromptRunnerModelCall {

		// Spec actions run through the prompt runner, which fires the request event
		// without an action.
		@Test
		void theLineSurvivesTheAbsentAction() {
			var snapshots = new ArrayList<List<String>>();
			var listener = new RunProgressEvents(null, (lines, draft) -> snapshots.add(lines));
			listener.onProcessEvent(new LlmRequestEvent<>(process, null, String.class, mock(LlmInteraction.class),
					mock(LlmMetadata.class), List.of()));
			assertThat(snapshots.get(0)).containsExactly("· model call llm");
		}

	}

	@Nested
	class aReplyStreaming {

		@Test
		void theFirstEventRegistersTheProcessAndTheDraftTypesPerModelCall() {
			var registry = new TokenDeltaRegistry();
			when(process.getId()).thenReturn("proc-1");
			var drafts = new ArrayList<String>();
			var listener = new RunProgressEvents(registry, (lines, draft) -> drafts.add(draft));
			var action = actionNamed("writeBrief");

			listener.onProcessEvent(new ActionExecutionStartEvent(process, action));
			assertThat(registry.hasSink("proc-1")).isTrue();

			registry.publish("proc-1", "Hello");
			registry.publish("proc-1", " world");
			assertThat(drafts.get(drafts.size() - 1)).isEqualTo("Hello world");

			// A new model call starts a new reply: the draft clears before the new
			// tokens.
			listener.onProcessEvent(new LlmRequestEvent<>(process, action, String.class, mock(LlmInteraction.class),
					mock(LlmMetadata.class), List.of()));
			assertThat(drafts.get(drafts.size() - 1)).isEmpty();

			registry.publish("proc-1", "New reply");
			assertThat(drafts.get(drafts.size() - 1)).isEqualTo("New reply");

			listener.detach();
			assertThat(registry.hasSink("proc-1")).isFalse();
		}

	}

	@Nested
	class aStructuredReply {

		@Test
		void theDraftTypesTheContentTextNotTheEnvelope() {
			var registry = new TokenDeltaRegistry();
			when(process.getId()).thenReturn("proc-1");
			var drafts = new ArrayList<String>();
			var listener = new RunProgressEvents(registry, (lines, draft) -> drafts.add(draft));

			listener.onProcessEvent(new ActionExecutionStartEvent(process, actionNamed("writeBrief")));
			registry.publish("proc-1", "{\"role\":\"assistant\",\"cont");
			registry.publish("proc-1", "ent\":\"Hello ");
			registry.publish("proc-1", "world\",\"role\":\"assistant\"}");

			// The envelope prefix is not typed while it arrives, the marker split
			// across two deltas still reads, and the envelope that follows the content
			// — a field order other than last — stays out.
			assertThat(drafts.get(1)).isEmpty();
			assertThat(drafts.get(2)).isEqualTo("Hello ");
			assertThat(drafts.get(3)).isEqualTo("Hello world");
		}

		@Test
		void theDraftTypesThePartsEnvelopeTextPart() {
			var registry = new TokenDeltaRegistry();
			when(process.getId()).thenReturn("proc-1");
			var drafts = new ArrayList<String>();
			var listener = new RunProgressEvents(registry, (lines, draft) -> drafts.add(draft));

			listener.onProcessEvent(new ActionExecutionStartEvent(process, actionNamed("writeBrief")));
			// The shape a schema-bound model answers a message type with: the message's
			// parts, the reply riding a text part's text field.
			registry.publish("proc-1",
					"{\"parts\":[{\"functionCall\":{\"id\":\"c1\",\"name\":\"noop\",\"args\":{}}},{\"te");
			registry.publish("proc-1", "xt\":\"8 multiplied by ");
			registry.publish("proc-1", "8 is 64.\"}]}");

			// The functionCall part and the envelope prefix are not typed, the field
			// marker split across two deltas still reads, and the reply is the text
			// part's text alone.
			assertThat(drafts.get(1)).isEmpty();
			assertThat(drafts.get(2)).isEqualTo("8 multiplied by ");
			assertThat(drafts.get(3)).isEqualTo("8 multiplied by 8 is 64.");
		}

		@Test
		void theDraftTypesTheReplyFieldEvenWhenAnEarlierFieldCarriesText() {
			var registry = new TokenDeltaRegistry();
			when(process.getId()).thenReturn("proc-1");
			var drafts = new ArrayList<String>();
			var listener = new RunProgressEvents(registry, (lines, draft) -> drafts.add(draft));

			listener.onProcessEvent(new ActionExecutionStartEvent(process, actionNamed("writeBrief")));
			// A reasoning part's text field serializes before the reply's text part.
			registry.publish("proc-1", "{\"parts\":[{\"reasoning\":{\"text\":\"still thinking");
			registry.publish("proc-1", "\"},{\"text\":\"the reply\"}]}");

			assertThat(drafts.get(2)).isEqualTo("the reply");
		}

	}

	private static Action actionNamed(String name) {
		var action = mock(Action.class);
		when(action.shortName()).thenReturn(name);
		return action;
	}

}
