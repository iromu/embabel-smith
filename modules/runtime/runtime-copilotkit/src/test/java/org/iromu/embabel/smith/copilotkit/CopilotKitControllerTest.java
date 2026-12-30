/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.copilotkit;

import java.util.List;
import java.util.Map;

import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.streaming.TokenDeltaRegistry;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The handshake the @copilotkit/vue provider makes before its first message, and the run
 * input contract the route reads.
 */
class CopilotKitControllerTest {

	@Test
	void theInfoHandshakeNamesTheOneAgentTheClientRegisters() throws Exception {
		var mvc = MockMvcBuilders
			.standaloneSetup(new CopilotKitController(null,
					new EmbabelSmithProperties(List.of("folder:x"), "HIGH", null, null, null), noTokenDeltas()))
			.build();
		mvc.perform(get("/api/copilotkit/info"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.mode").value("sse"))
			.andExpect(jsonPath("$.agents.default.name").value("runtime-copilotkit"))
			// Every thread endpoint off: the self-hosted runtime keeps no server-side
			// threads, so the client must not try to list or connect them.
			.andExpect(jsonPath("$.threadEndpoints.list").value(false))
			.andExpect(jsonPath("$.threadEndpoints.realtimeMetadata").value(false))
			.andExpect(jsonPath("$.suggestions").value(false));
	}

	@Test
	void thePickedGoalRidesTheRunAsForwardedProps() {
		var input = Map.<String, Object>of("forwardedProps", Map.of("goal", "explainerComplete"));
		assertThat(CopilotKitController.goalFrom(input)).isEqualTo("explainerComplete");
	}

	@Test
	void anUnpickedMessageCarriesNoGoalSoTheEngineRanks() {
		assertThat(CopilotKitController.goalFrom(Map.of("forwardedProps", Map.of("other", "value")))).isNull();
		assertThat(CopilotKitController.goalFrom(Map.of())).isNull();
	}

	@Test
	void theRunInputIsTheLastUserMessage() {
		var input = Map.<String, Object>of("messages", List.of(Map.of("role", "user", "content", "first"),
				Map.of("role", "assistant", "content", "reply"), Map.of("role", "user", "content", "second")));
		assertThat(CopilotKitController.lastUserText(input)).isEqualTo("second");
		assertThat(CopilotKitController.lastUserText(Map.of())).isNull();
	}

	@Test
	void theSnapshotCarriesTheLinesAndTheDraftTogether() {
		var snapshot = CopilotKitController.stateSnapshot(List.of("▸ writeBrief"), "Hello").get("snapshot");
		assertThat(snapshot.get("progress").get(0).asText()).isEqualTo("▸ writeBrief");
		assertThat(snapshot.get("draft").asText()).isEqualTo("Hello");
	}

	@Test
	void theRunErrorCarriesAStableMessageAndNotTheFailureDetail() {
		var event = CopilotKitController.runError(new IllegalStateException("secret /path/internal detail"));

		assertThat(event.get("message").asText()).isEqualTo("the run failed");
	}

	private static ObjectProvider<TokenDeltaRegistry> noTokenDeltas() {
		// A boot without the streaming switch: the mock has no registry to give.
		return mock();
	}

}
