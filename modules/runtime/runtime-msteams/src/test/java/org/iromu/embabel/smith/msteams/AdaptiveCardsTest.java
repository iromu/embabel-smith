/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AdaptiveCardsTest {

	@Nested
	class TheReplyCard {

		@Test
		void statesTheSchemaAndVersionTheChannelRendererReads() {
			var card = AdaptiveCards.replyCard("the answer");
			assertThat(card.path("type").asText()).isEqualTo("AdaptiveCard");
			assertThat(card.path("$schema").asText()).isEqualTo("http://adaptivecards.io/schemas/adaptive-card.json");
			assertThat(card.path("version").asText()).isEqualTo("1.5");
		}

		@Test
		void carriesTheTextAsAWrappedBlock() {
			var block = AdaptiveCards.replyCard("the answer").path("body").get(0);
			assertThat(block.path("type").asText()).isEqualTo("TextBlock");
			assertThat(block.path("text").asText()).isEqualTo("the answer");
			assertThat(block.path("wrap").asBoolean()).isTrue();
		}

	}

	@Nested
	class TheAttachment {

		@Test
		void namesTheAdaptiveContentTypeTheChannelRenders() {
			var attachment = AdaptiveCards.attachment(AdaptiveCards.replyCard("the answer"));
			assertThat(attachment.path("contentType").asText()).isEqualTo("application/vnd.microsoft.card.adaptive");
			assertThat(attachment.path("content").path("type").asText()).isEqualTo("AdaptiveCard");
		}

	}

}
