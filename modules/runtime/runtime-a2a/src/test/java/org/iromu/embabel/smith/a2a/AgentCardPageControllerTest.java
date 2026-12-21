/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import java.util.List;

import com.embabel.agent.a2a.server.AgentCardHandler;
import io.a2a.spec.AgentCapabilities;
import io.a2a.spec.AgentCard;
import io.a2a.spec.AgentProvider;
import io.a2a.spec.AgentSkill;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AgentCardPageControllerTest {

	private final AgentCardHandler cardHandler = mock(AgentCardHandler.class);

	private final AgentCardPageController controller = new AgentCardPageController(this.cardHandler);

	@Nested
	class ThePageItself {

		@Test
		void itIsHtmlCarryingTheCard() {
			giveCard(cardWith(List.of(theBriefSkill())));

			var response = controller.agentCardPage(new MockHttpServletRequest());

			assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.TEXT_HTML);
			assertThat(response.getBody()).contains("<h1>test-platform</h1>")
				.contains("A test platform")
				.contains("<strong>briefDone</strong>")
				.contains("The topic brief has been extracted")
				.contains("/a2a/.well-known/agent.json");
		}

	}

	@Nested
	class TheThemeFollowsTheSystemAndCanBeToggled {

		@Test
		void itSwitchesTokensOnTheSystemSchemeAndExposesAnOverrideAndAToggle() {
			giveCard(cardWith(List.of(theBriefSkill())));

			var body = controller.agentCardPage(new MockHttpServletRequest()).getBody();

			assertThat(body).contains("color-scheme: light dark")
				.contains("light-dark(")
				.contains("data-theme")
				.contains("theme-toggle");
		}

	}

	@Nested
	class AReadableSourceThatExportsNoGoals {

		@Test
		void thePageSaysNoSkillsAndOmitsTheList() {
			giveCard(cardWith(List.of()));

			var body = controller.agentCardPage(new MockHttpServletRequest()).getBody();

			assertThat(body).contains("No skills.").doesNotContain("<ul>");
		}

	}

	@Nested
	class WhenTheCardCarriesMarkup {

		@Test
		void thePageEscapesIt() {
			var skill = new AgentSkill("x", "<script>alert(1)</script>", "<b>bold</b> name", List.of(), List.of(),
					List.of("application/json"), List.of("application/json"), null);
			giveCard(cardWith(List.of(skill)));

			var body = controller.agentCardPage(new MockHttpServletRequest()).getBody();

			assertThat(body).doesNotContain("<script>alert(1)</script>")
				.doesNotContain("<b>bold</b>")
				.contains("&lt;script&gt;");
		}

	}

	private void giveCard(AgentCard card) {
		when(this.cardHandler.agentCard(anyString(), anyString(), anyInt())).thenReturn(card);
	}

	private static AgentCard cardWith(List<AgentSkill> skills) {
		return new AgentCard.Builder().name("test-platform")
			.description("A test platform")
			.url("http://127.0.0.1:18090/a2a")
			.provider(new AgentProvider("Embabel", "https://embabel.com"))
			.version("0.1.0-SNAPSHOT")
			.documentationUrl("https://embabel.com/docs")
			.capabilities(new AgentCapabilities.Builder().streaming(true)
				.pushNotifications(false)
				.stateTransitionHistory(false)
				.extensions(List.of())
				.build())
			.defaultInputModes(List.of("application/json"))
			.defaultOutputModes(List.of("application/json"))
			.skills(skills)
			.supportsAuthenticatedExtendedCard(false)
			.protocolVersion("0.3.0")
			.build();
	}

	private static AgentSkill theBriefSkill() {
		return new AgentSkill("briefDone", "briefDone", "The topic brief has been extracted", List.of(), List.of(),
				List.of("application/json"), List.of("application/json"), null);
	}

}
