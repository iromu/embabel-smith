/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

// What a posted activity becomes. A message runs the engine — the goal is the engine's
// to choose — answered with an Adaptive Card or plain text. A conversationUpdate that
// added the bot or a new participant earns the disclosure greeting; an invoke earns a
// run when it carries a message. Everything else is acknowledged, nothing more.
//
// The delivery mode decides where the reply travels: echo answers inside the HTTP
// response, which is what the Agents Playground and the emulator read; connector
// acknowledges at once and sends off the render thread, because a channel that waits
// on a slow run times out and retries the delivery — and a retry is a second run.
@Component
public class ActivityRouter {

	private static final Logger log = LoggerFactory.getLogger(ActivityRouter.class);

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private final AgentSpecRunService runService;

	private final String sourceUri;

	private final TrustTier tier;

	private final MsTeamsSurfaceProperties surface;

	// Present only in connector delivery: the echo mode never needs the connector.
	private final ObjectProvider<BotConnectorClient> connector;

	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	public ActivityRouter(AgentSpecRunService runService, EmbabelSmithProperties settings,
			MsTeamsSurfaceProperties surface, ObjectProvider<BotConnectorClient> connector) {
		this.runService = runService;
		this.sourceUri = settings.sourceOr("");
		this.tier = TrustTier.valueOf(settings.trustTierOr("HIGH").toUpperCase(Locale.ROOT));
		this.surface = surface;
		this.connector = connector;
	}

	public List<ObjectNode> handle(TeamsActivity activity) {
		var type = (activity.type() != null) ? activity.type() : "";
		return switch (type) {
			case "message" -> runAndReply(activity, activity.textForRun());
			case "conversationUpdate" -> conversationUpdate(activity);
			case "invoke" -> invoke(activity);
			default -> {
				// Reactions, read receipts, installation updates: acknowledged, and
				// nothing this surface does with them.
				log.debug("acknowledging a {} activity without a reply", type);
				yield List.of();
			}
		};
	}

	private List<ObjectNode> runAndReply(TeamsActivity activity, String text) {
		if ((text == null) || text.isBlank()) {
			return List.of();
		}
		if (this.surface.connectorDelivery()) {
			this.executor.submit(() -> runThenSend(activity, text));
			return List.of();
		}
		return List.of(runReply(activity, text));
	}

	private void runThenSend(TeamsActivity activity, String text) {
		try {
			sendTyping(activity);
			deliver(activity, runReply(activity, text));
		}
		catch (RuntimeException ex) {
			log.error("the run's reply could not be delivered", ex);
		}
	}

	// The run's own report as the surface states it: the goal's output on success, the
	// run's error on failure — a refusal the engine already reports is a reply the
	// channel can carry, not an HTTP failure the channel would retry. A spec that
	// declared a response mapping answers with the rich card its mapping draws.
	private ObjectNode runReply(TeamsActivity activity, String text) {
		try {
			var result = this.runService.run(this.sourceUri, null, text, null, this.tier);
			var card = result.success() ? AdaptiveCardEmitter.cardFor(result) : null;
			if ((card != null) && this.surface.cardsEnabled()) {
				return cardReplyFor(activity, card);
			}
			var reply = result.success() ? result.output() : result.error();
			return replyFor(activity, (reply != null) ? reply : "The run finished without a message.");
		}
		catch (RuntimeException ex) {
			log.error("the run failed before it could report", ex);
			return replyFor(activity, "The run failed: " + ex.getMessage());
		}
	}

	// The disclosure fires once per update that added the bot or a new participant — the
	// two moments Article 50 names — and [Bot Name] in the configured greeting resolves
	// to the bot's own display name; a greeting carrying no token passes through whole.
	private List<ObjectNode> conversationUpdate(TeamsActivity activity) {
		if (!activity.botWasAdded() && !activity.participantWasAdded()) {
			return List.of();
		}
		var greeting = replyFor(activity, disclosureFor(activity));
		if (this.surface.connectorDelivery()) {
			this.executor.submit(() -> {
				try {
					deliver(activity, greeting);
				}
				catch (RuntimeException ex) {
					log.error("the greeting could not be delivered", ex);
				}
			});
			return List.of();
		}
		return List.of(greeting);
	}

	// The configured greeting with [Bot Name] resolved to the bot's display name; an
	// update that names no bot leaves the token standing rather than inventing a name.
	private String disclosureFor(TeamsActivity activity) {
		var botName = activity.botName();
		return (botName != null) ? this.surface.greeting().replace("[Bot Name]", botName) : this.surface.greeting();
	}

	private List<ObjectNode> invoke(TeamsActivity activity) {
		if ("typing".equals(activity.name())) {
			return List.of();
		}
		var message = messageFromValue(activity.value());
		if (message == null) {
			log.debug("acknowledging an invoke named {} without a run", activity.name());
			return List.of();
		}
		return runAndReply(activity, message);
	}

	// The card-action contract this surface answers: an Adaptive Card action whose data
	// carries a message — under any of the three names a card author is likely to give
	// it — starts a run with that text. Any other invoke is acknowledged.
	private static String messageFromValue(JsonNode value) {
		if (value == null) {
			return null;
		}
		for (var field : List.of("message", "input", "text")) {
			var node = value.get(field);
			if ((node != null) && node.isTextual() && !node.asText().isBlank()) {
				return node.asText();
			}
		}
		return null;
	}

	private ObjectNode replyFor(TeamsActivity activity, String text) {
		var reply = MAPPER.createObjectNode();
		reply.put("type", "message");
		reply.put("id", UUID.randomUUID().toString());
		reply.put("timestamp", Instant.now().toString());
		copyIdentity(reply, activity);
		if (this.surface.cardsEnabled()) {
			reply.putArray("attachments").add(AdaptiveCards.attachment(AdaptiveCards.replyCard(text)));
		}
		else {
			reply.put("text", text);
		}
		return reply;
	}

	private ObjectNode cardReplyFor(TeamsActivity activity, ObjectNode card) {
		var reply = MAPPER.createObjectNode();
		reply.put("type", "message");
		reply.put("id", UUID.randomUUID().toString());
		reply.put("timestamp", Instant.now().toString());
		copyIdentity(reply, activity);
		reply.putArray("attachments").add(AdaptiveCards.attachment(card));
		return reply;
	}

	// The reply stands where the activity stood: the bot answers as itself to the
	// speaker, in the conversation the message arrived on.
	private static void copyIdentity(ObjectNode reply, TeamsActivity activity) {
		if (activity.conversation() != null) {
			reply.putObject("conversation").put("id", activity.conversation().id());
		}
		if (activity.recipient() != null) {
			reply.set("from", MAPPER.valueToTree(activity.recipient()));
		}
		if (activity.from() != null) {
			reply.set("recipient", MAPPER.valueToTree(activity.from()));
		}
	}

	// One typing pulse before a connector-mode run: the indicator fades after a few
	// seconds, so a long run goes quiet again — a second pulse would need a scheduler
	// this thin layer does not carry.
	private void sendTyping(TeamsActivity activity) {
		var client = this.connector.getIfAvailable();
		if ((client == null) || (activity.serviceUrl() == null) || (activity.conversation() == null)
				|| !isBotFrameworkUrl(activity.serviceUrl())) {
			return;
		}
		var typing = MAPPER.createObjectNode();
		typing.put("type", "invoke");
		typing.put("name", "typing");
		copyIdentity(typing, activity);
		client.sendToConversation(activity.serviceUrl(), activity.conversation().id(), UUID.randomUUID().toString(),
				typing);
	}

	private void deliver(TeamsActivity activity, ObjectNode reply) {
		var client = this.connector.getIfAvailable();
		if ((client == null) || (activity.serviceUrl() == null) || (activity.conversation() == null)
				|| (activity.conversation().id() == null)) {
			log.warn("the reply was not sent: the activity names no serviceUrl or conversation");
			return;
		}
		if (!isBotFrameworkUrl(activity.serviceUrl())) {
			log.warn("the reply was not sent: the activity's serviceUrl is not a Bot Framework URL");
			return;
		}
		client.sendToConversation(activity.serviceUrl(), activity.conversation().id(), UUID.randomUUID().toString(),
				reply);
	}

	// The connector sends with the bot's tenant token, so the destination is pinned to
	// the channel's own domain: a posted activity's serviceUrl is attacker-chosen text,
	// and the validator only compares it against the token's claim when the claim exists.
	private static boolean isBotFrameworkUrl(String serviceUrl) {
		try {
			var uri = URI.create(serviceUrl);
			var host = (uri.getHost() != null) ? uri.getHost().toLowerCase(Locale.ROOT) : null;
			return "https".equals(uri.getScheme()) && (host != null)
					&& (host.equals("botframework.com") || host.endsWith(".botframework.com"));
		}
		catch (IllegalArgumentException ex) {
			return false;
		}
	}

}
