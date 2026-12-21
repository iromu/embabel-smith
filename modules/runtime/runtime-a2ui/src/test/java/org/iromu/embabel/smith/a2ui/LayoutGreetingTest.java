/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.util.List;

import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LayoutGreetingTest {

	@Nested
	class theGreetingTheLayoutServes {

		@Test
		void itIsOneOfTheConfiguredSentences() {
			var controller = new A2uiController(null, new EmbabelSmithProperties(null, null, null, null, null),
					new GreetingsProperties(List.of("First?", "Second?")));
			assertThat(List.of("First?", "Second?")).contains((String) controller.layout().get("greeting"));
		}

		@Test
		void anEmptyConfigurationServesTheBuiltInSentences() {
			var controller = new A2uiController(null, new EmbabelSmithProperties(null, null, null, null, null),
					new GreetingsProperties(List.of()));
			assertThat(List.of("How can I help you today?", "Ready when you are", "What's on your mind today?"))
				.contains((String) controller.layout().get("greeting"));
		}

	}

}
