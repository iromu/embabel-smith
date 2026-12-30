/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import java.util.List;
import java.util.Map;

import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.specformat.model.Presentation;
import org.iromu.embabel.smith.specformat.model.ResponseWidget;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import org.springframework.beans.factory.ObjectProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// The routing decisions, read off the router's own answers: what a posted activity
// becomes, and where the reply travels in each delivery mode.
@ExtendWith(MockitoExtension.class)
class ActivityRouterTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@Mock
	private AgentSpecRunService runService;

	@Mock
	private ObjectProvider<BotConnectorClient> connector;

	@Mock
	private BotConnectorClient client;

	private ActivityRouter router;

	@BeforeEach
	void setUp() {
		this.router = buildRouter(new EmbabelSmithProperties(List.of("folder:test"), "HIGH", null, null, null),
				new MsTeamsSurfaceProperties(null, null, false, null, "echo", true, "the greeting"));
	}

	private ActivityRouter buildRouter(EmbabelSmithProperties settings, MsTeamsSurfaceProperties surface) {
		return new ActivityRouter(this.runService, settings, surface, this.connector);
	}

	@Nested
	class ForAMessageActivity {

		@Test
		void runsTheEngineWithTheMentionsStripped() {
			when(runService.run(anyString(), isNull(), anyString(), isNull(), any()))
				.thenReturn(new AgentSpecRunService.RunResult(true, "4", null, null));
			var activity = new TeamsActivity("message", "act-1", "https://svc.example", "msteams", null, null, null,
					"<at>Smith</at> what is 2+2", null, null, null, null, null);

			router.handle(activity);

			verify(runService).run(eq("folder:test"), isNull(), eq("what is 2+2"), isNull(), eq(TrustTier.HIGH));
		}

		@Test
		void answersWithTheRichCardTheSpecsResponseMappingDraws() {
			var presentation = new Presentation("detail", Map.of(),
					Map.of("answer", new ResponseWidget("text", null, null)));
			var result = new AgentSpecRunService.RunResult(true, null, MAPPER.createObjectNode().put("answer", "42"),
					null, null, List.of(), presentation);
			when(runService.run(anyString(), isNull(), anyString(), isNull(), any())).thenReturn(result);

			var replies = router.handle(messageActivity("what is 2+2", "convo-1"));

			var body = replies.get(0).path("attachments").get(0).path("content").path("body");
			assertThat(body).hasSize(2);
			assertThat(body.get(0).path("text").asText()).isEqualTo("Answer");
			assertThat(body.get(1).path("text").asText()).isEqualTo("42");
		}

		@Test
		void answersWithTheTextCardWhenTheSpecDeclaresNoResponseMapping() {
			when(runService.run(anyString(), isNull(), anyString(), isNull(), any()))
				.thenReturn(new AgentSpecRunService.RunResult(true, "4", null, null));
			var activity = messageActivity("what is 2+2", "convo-1");

			var replies = router.handle(activity);

			assertThat(replies).hasSize(1);
			var reply = replies.get(0);
			assertThat(reply.path("type").asText()).isEqualTo("message");
			assertThat(reply.path("conversation").path("id").asText()).isEqualTo("convo-1");
			assertThat(reply.path("attachments").get(0).path("contentType").asText())
				.isEqualTo(AdaptiveCards.CONTENT_TYPE);
			assertThat(reply.path("attachments").get(0).path("content").path("body").get(0).path("text").asText())
				.isEqualTo("4");
		}

		@Test
		void answersWithTheTextWhenCardsAreOff() {
			var cardsOff = buildRouter(new EmbabelSmithProperties(List.of("folder:test"), "HIGH", null, null, null),
					new MsTeamsSurfaceProperties(null, null, false, null, "echo", false, "the greeting"));
			when(runService.run(anyString(), isNull(), anyString(), isNull(), any()))
				.thenReturn(new AgentSpecRunService.RunResult(true, "4", null, null));

			var replies = cardsOff.handle(messageActivity("what is 2+2", "convo-1"));

			assertThat(replies.get(0).path("text").asText()).isEqualTo("4");
			assertThat(replies.get(0).has("attachments")).isFalse();
		}

		@Test
		void carriesTheRunErrorWhenTheRunFails() {
			when(runService.run(anyString(), isNull(), anyString(), isNull(), any()))
				.thenReturn(new AgentSpecRunService.RunResult(false, null, "the model refused", null));

			var replies = router.handle(messageActivity("what is 2+2", "convo-1"));

			assertThat(
					replies.get(0).path("attachments").get(0).path("content").path("body").get(0).path("text").asText())
				.isEqualTo("the model refused");
		}

		@Test
		void answersNothingWhenTheMessageCarriesNoText() {
			var replies = router.handle(messageActivity("   ", "convo-1"));

			assertThat(replies).isEmpty();
			verify(runService, never()).run(anyString(), any(), any(), any(), any());
		}

	}

	@Nested
	class ForAConversationUpdate {

		@Test
		void greetsWhenTheUpdateAddedTheBot() {
			var activity = new TeamsActivity("conversationUpdate", "act-2", "https://svc.example", "msteams", null,
					new TeamsActivity.ChannelAccount("bot-1", "Smith", null), null, null, null, null, null,
					List.of(new TeamsActivity.ChannelAccount("bot-1", "Smith", null)), null);

			var replies = router.handle(activity);

			assertThat(replies).hasSize(1);
			assertThat(
					replies.get(0).path("attachments").get(0).path("content").path("body").get(0).path("text").asText())
				.isEqualTo("the greeting");
		}

		@Test
		void disclosesWhenTheUpdateAddedANewParticipantAlone() {
			var activity = new TeamsActivity("conversationUpdate", "act-2", "https://svc.example", "msteams", null,
					new TeamsActivity.ChannelAccount("bot-1", "Smith", null), null, null, null, null, null,
					List.of(new TeamsActivity.ChannelAccount("user-9", "Alex", null)), null);

			var replies = router.handle(activity);

			assertThat(replies).hasSize(1);
			assertThat(
					replies.get(0).path("attachments").get(0).path("content").path("body").get(0).path("text").asText())
				.isEqualTo("the greeting");
		}

		@Test
		void resolvesTheBotNameTheGreetingLeavesStanding() {
			var namedRouter = buildRouter(new EmbabelSmithProperties(List.of("folder:test"), "HIGH", null, null, null),
					new MsTeamsSurfaceProperties(null, null, false, null, "echo", true,
							"I'm [Bot Name], an assistant"));
			var activity = new TeamsActivity("conversationUpdate", "act-2", "https://svc.example", "msteams", null,
					new TeamsActivity.ChannelAccount("bot-1", "Smith", null), null, null, null, null, null,
					List.of(new TeamsActivity.ChannelAccount("bot-1", "Smith", null)), null);

			var replies = namedRouter.handle(activity);

			assertThat(
					replies.get(0).path("attachments").get(0).path("content").path("body").get(0).path("text").asText())
				.isEqualTo("I'm Smith, an assistant");
		}

		@Test
		void answersNothingWhenTheUpdateAddedNoOne() {
			var activity = new TeamsActivity("conversationUpdate", "act-2", "https://svc.example", "msteams", null,
					new TeamsActivity.ChannelAccount("bot-1", "Smith", null), null, null, null, null, null, List.of(),
					null);

			assertThat(router.handle(activity)).isEmpty();
		}

		@Test
		void disclosesOnceWhenOneUpdateAddedTheBotAndAParticipant() {
			var activity = new TeamsActivity("conversationUpdate", "act-2", "https://svc.example", "msteams", null,
					new TeamsActivity.ChannelAccount("bot-1", "Smith", null), null, null, null, null, null,
					List.of(new TeamsActivity.ChannelAccount("bot-1", "Smith", null),
							new TeamsActivity.ChannelAccount("user-9", "Alex", null)),
					null);

			assertThat(router.handle(activity)).hasSize(1);
		}

	}

	@Nested
	class ForAnInvoke {

		@Test
		void acknowledgesTypingSilently() {
			var activity = new TeamsActivity("invoke", "act-3", "https://svc.example", "msteams", null, null, null,
					null, "typing", null, null, null, null);

			assertThat(router.handle(activity)).isEmpty();
			verify(runService, never()).run(anyString(), any(), any(), any(), any());
		}

		@Test
		void runsTheMessageTheCardActionCarries() {
			when(runService.run(anyString(), isNull(), anyString(), isNull(), any()))
				.thenReturn(new AgentSpecRunService.RunResult(true, "4", null, null));
			var value = MAPPER.createObjectNode();
			value.put("message", "what is 2+2");
			var activity = new TeamsActivity("invoke", "act-3", "https://svc.example", "msteams", null, null, null,
					null, "adaptiveCard/action", value, null, null, null);

			var replies = router.handle(activity);

			verify(runService).run(eq("folder:test"), isNull(), eq("what is 2+2"), isNull(), eq(TrustTier.HIGH));
			assertThat(replies).hasSize(1);
		}

		@Test
		void acknowledgesOtherInvokesWithoutARun() {
			var value = MAPPER.createObjectNode();
			value.put("state", "opaque");
			var activity = new TeamsActivity("invoke", "act-3", "https://svc.example", "msteams", null, null, null,
					null, "signin/verifyState", value, null, null, null);

			assertThat(router.handle(activity)).isEmpty();
			verify(runService, never()).run(anyString(), any(), any(), any(), any());
		}

	}

	@Nested
	class ForAnyOtherActivityType {

		@Test
		void acknowledgesWithoutAReply() {
			var activity = new TeamsActivity("messageReaction", "act-4", "https://svc.example", "msteams", null, null,
					null, null, null, null, null, null, null);

			assertThat(router.handle(activity)).isEmpty();
			verify(runService, never()).run(anyString(), any(), any(), any(), any());
		}

	}

	@Nested
	class InConnectorDelivery {

		@BeforeEach
		void useConnectorDelivery() {
			// The outer field by simple name: this.router would denote the inner
			// instance,
			// which holds no such field.
			router = buildRouter(new EmbabelSmithProperties(List.of("folder:test"), "HIGH", null, null, null),
					new MsTeamsSurfaceProperties(null, null, true, null, "connector", true, "the greeting"));
		}

		@Test
		void acknowledgesAtOnceAndSendsTheReplyOffTheRequestThread() {
			when(runService.run(anyString(), isNull(), anyString(), isNull(), any()))
				.thenReturn(new AgentSpecRunService.RunResult(true, "4", null, null));
			when(connector.getIfAvailable()).thenReturn(client);

			var replies = router.handle(messageActivity("hi", "convo-1"));

			assertThat(replies).isEmpty();
			verify(client, timeout(5000)).sendToConversation(eq("https://botframework.com"), eq("convo-1"), anyString(),
					argThat((ObjectNode node) -> "message".equals(node.path("type").asText())
							&& "4".equals(node.path("attachments")
								.get(0)
								.path("content")
								.path("body")
								.get(0)
								.path("text")
								.asText())));
		}

		@Test
		void pulsesTypingBeforeTheRunAnswers() {
			when(runService.run(anyString(), isNull(), anyString(), isNull(), any()))
				.thenReturn(new AgentSpecRunService.RunResult(true, "4", null, null));
			when(connector.getIfAvailable()).thenReturn(client);

			router.handle(messageActivity("hi", "convo-1"));

			verify(client, timeout(5000)).sendToConversation(eq("https://botframework.com"), eq("convo-1"), anyString(),
					argThat((ObjectNode node) -> "typing".equals(node.path("name").asText())));
		}

		@Test
		void refusesToSendToAServiceUrlOffTheChannelDomain() {
			when(runService.run(anyString(), isNull(), anyString(), isNull(), any()))
				.thenReturn(new AgentSpecRunService.RunResult(true, "4", null, null));
			when(connector.getIfAvailable()).thenReturn(client);
			var activity = new TeamsActivity("message", "act-1", "https://evil.example", "msteams",
					new TeamsActivity.ChannelAccount("user-9", "Alex", null),
					new TeamsActivity.ChannelAccount("bot-1", "Smith", null),
					new TeamsActivity.ConversationAccount("convo-1", null, "personal", false), "hi", null, null, null,
					null, null);

			router.handle(activity);

			verify(client, after(1500).never()).sendToConversation(any(), any(), any(), any());
		}

	}

	// The record's order is from, recipient, conversation: the message arrives from the
	// user and is addressed to the bot. The serviceUrl is a Bot Framework URL because
	// connector delivery refuses any other destination.
	private static TeamsActivity messageActivity(String text, String conversationId) {
		return new TeamsActivity("message", "act-1", "https://botframework.com", "msteams",
				new TeamsActivity.ChannelAccount("user-9", "Alex", null),
				new TeamsActivity.ChannelAccount("bot-1", "Smith", null),
				new TeamsActivity.ConversationAccount(conversationId, null, "personal", false), text, null, null, null,
				null, null);
	}

}
