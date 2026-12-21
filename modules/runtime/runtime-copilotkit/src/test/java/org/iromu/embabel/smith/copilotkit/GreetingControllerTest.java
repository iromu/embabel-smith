/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.copilotkit;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The welcome screen's greeting — one random sentence from the configured list, and
 * nothing at all when the list states none.
 */
class GreetingControllerTest {

	private static final List<String> SENTENCES = List.of("How can I help you today?", "Ready when you are",
			"What's on your mind today?");

	@Test
	void theGreetingIsAlwaysOneOfTheConfiguredSentences() throws Exception {
		var mvc = controllerOver(SENTENCES);
		for (var draw = 0; draw < 50; draw++) {
			assertThat(greeted(mvc)).isIn(SENTENCES);
		}
	}

	@Test
	void aSingleConfiguredSentenceIsGreetedWithEveryDraw() throws Exception {
		var mvc = controllerOver(List.of("Ready when you are"));
		for (var draw = 0; draw < 10; draw++) {
			assertThat(greeted(mvc)).isEqualTo("Ready when you are");
		}
	}

	@Test
	void blankSentencesAreNeverGreetedWith() throws Exception {
		var mvc = controllerOver(List.of("  ", "", "Ready when you are"));
		for (var draw = 0; draw < 10; draw++) {
			assertThat(greeted(mvc)).isEqualTo("Ready when you are");
		}
	}

	@Test
	void anEmptyOrUnconfiguredListAnswersEmptyAndLeavesTheChatDefault() throws Exception {
		assertThat(greeted(controllerOver(List.of()))).isEmpty();
		assertThat(greeted(controllerOver(null))).isEmpty();
	}

	private static MockMvc controllerOver(List<String> greetings) {
		return MockMvcBuilders.standaloneSetup(new GreetingController(new CopilotKitChatProperties(greetings))).build();
	}

	private static String greeted(MockMvc mvc) throws Exception {
		return mvc.perform(get("/api/greeting"))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
	}

}
