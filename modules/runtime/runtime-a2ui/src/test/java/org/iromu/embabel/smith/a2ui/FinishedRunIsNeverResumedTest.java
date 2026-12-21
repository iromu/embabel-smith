/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import io.a2a.spec.DataPart;
import io.a2a.spec.Message;
import io.a2a.spec.MessageSendParams;
import io.a2a.spec.SendMessageRequest;
import io.a2a.spec.SendMessageResponse;
import io.a2a.spec.Task;
import io.a2a.spec.TextPart;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.iromu.embabel.smith.trace.TraceStore;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class FinishedRunIsNeverResumedTest {

	@Test
	void theContinuationStartsAFreshRunAndTouchesNothingElse() {
		var runService = mock(AgentSpecRunService.class);
		// The engine answers the action with a fresh run: its own identifier, its own
		// trace.
		when(runService.run(any(), any(), any(), any(), any())).thenReturn(new AgentSpecRunService.RunResult(true,
				"the brief", null, trace("run-the-action-starts"), List.of(), null));
		var handler = new A2uiA2ARequestHandler(runService, mock(TraceStore.class), "folder:../../../agent-specs",
				TrustTier.HIGH, null);

		// An action arrives after the run that produced the surface has finished. It
		// rides the wire as the extension's renderer-to-agent message: the action's name
		// and resolved selections in a DataPart — and no run identity anywhere.
		var action = new DataPart(
				Map.of(A2uiA2ARequestHandler.A2UI_MESSAGES_KEY,
						List.of(Map.of("version", "1.0", "action",
								Map.of("name", "explainWidget", "context", Map.of("topic", "quantum-widget"),
										"surfaceId", "run-the-surface", "sourceComponentId", "button-explain",
										"timestamp", "2026-12-05T00:00:00Z")))),
				Map.of("mimeType", A2uiA2ARequestHandler.A2UI_MIME_TYPE));
		var message = new Message(Message.Role.USER, List.of(new TextPart("explain the widget"), action), "msg-1", null,
				null, null, Map.of(A2uiA2ARequestHandler.RENDERER_CAPABILITIES_KEY, Map.of("1.0", Map.of())), null);
		var response = (SendMessageResponse) handler.handleJsonRpc(new SendMessageRequest("req-1",
				new MessageSendParams(message, null, Map.of("goal", "explainerComplete", "planner", "GOAP"))));

		// The continuation travels the wire's shapes: the goal and the planner under the
		// request metadata keys, the message and the action's context as the input.
		verify(runService).run("folder:../../../agent-specs", "explainerComplete",
				"explain the widget\ntopic: quantum-widget", "GOAP", TrustTier.HIGH);
		// Nothing else is touched: the one ask of the engine is a fresh run — no resume
		// is attempted, and there is no resume to attempt.
		verifyNoMoreInteractions(runService);

		// The fresh run answers: its own identifier carries the task.
		assertThat(((Task) response.getResult()).getId()).isEqualTo("run-the-action-starts");
	}

	private static TraceRecord trace(String runId) {
		return new TraceRecord(runId, Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs/explainer", null, null),
				new TraceRecord.PackRef("explainer", "hash-explainer"), "explainerComplete",
				"explain the widget\ntopic: quantum-widget", "GOAP", "HIGH",
				List.of(new TraceRecord.StepRecord("writeExplainer", "completed", 10L, "wrote")), true, null,
				"the brief");
	}

}
