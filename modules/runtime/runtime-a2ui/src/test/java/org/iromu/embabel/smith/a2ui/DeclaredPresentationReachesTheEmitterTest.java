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
import org.iromu.embabel.smith.specformat.model.Presentation;
import org.iromu.embabel.smith.trace.TraceRecord;
import org.iromu.embabel.smith.trace.TraceStore;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The stand-in declares a flow the default renders differently, so a dropped declaration
 * fails here.
 */
class DeclaredPresentationReachesTheEmitterTest {

	@Test
	void theRunAnswersWithTheRunsDeclaration() {
		var runService = mock(AgentSpecRunService.class);
		when(runService.run(any(), any(), any(), any(), any()))
			.thenReturn(new AgentSpecRunService.RunResult(true, "the brief", null, trace("run-the-declared-flow"),
					List.of(), new Presentation("form", Map.of("topic", "TopicBrief"))));
		var handler = new A2uiA2ARequestHandler(runService, mock(TraceStore.class), "folder:../../../agent-specs",
				TrustTier.HIGH, null);

		// The renderer offers A2UI for the extension's version, so the run's answer is a
		// surface DataPart rather than plain text.
		var message = new Message(Message.Role.USER, List.of(new TextPart("quantum computing")), "msg-1", null, null,
				null, Map.of(A2uiA2ARequestHandler.RENDERER_CAPABILITIES_KEY, Map.of("1.0", Map.of())), null);
		var response = (SendMessageResponse) handler
			.handleJsonRpc(new SendMessageRequest("req-1", new MessageSendParams(message, null, Map.of())));

		var messages = surfaceMessages(response);
		// The declaration selected the flow: the form surface, where a lost declaration
		// would have answered with the run record's default surface under the run's id.
		var created = (Map<?, ?>) messages.get(0).get("createSurface");
		assertThat(created.get("surfaceId")).isEqualTo("form-surface");
		var components = (List<?>) ((Map<?, ?>) messages.get(1).get("updateComponents")).get("components");
		var field = componentById(components, "field_topic");
		assertThat(field.get("component")).isEqualTo("TextField");
		assertThat(((Map<?, ?>) field.get("value")).get("@path")).isEqualTo("/form/topic");
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> surfaceMessages(SendMessageResponse response) {
		var task = (Task) response.getResult();
		var part = (DataPart) task.getArtifacts().get(0).parts().get(0);
		return (List<Map<String, Object>>) part.getData().get(A2uiA2ARequestHandler.A2UI_MESSAGES_KEY);
	}

	private static Map<?, ?> componentById(List<?> components, String id) {
		for (var component : components) {
			var map = (Map<?, ?>) component;
			if (id.equals(map.get("id"))) {
				return map;
			}
		}
		throw new AssertionError("no component with id " + id);
	}

	private static TraceRecord trace(String runId) {
		return new TraceRecord(runId, Instant.parse("2026-12-05T00:00:00Z"),
				new TraceRecord.SourceRef("folder:agent-specs/topic-brief", null, null),
				new TraceRecord.PackRef("topic-brief", "hash-topic-brief"), "topicBriefProduced", "quantum computing",
				"GOAP", "HIGH", List.of(new TraceRecord.StepRecord("writeBrief", "completed", 10L, "wrote")), true,
				null, "the brief");
	}

}
