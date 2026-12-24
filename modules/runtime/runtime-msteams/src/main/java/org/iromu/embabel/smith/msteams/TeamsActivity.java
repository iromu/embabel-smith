/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.JsonNode;

// The slice of a Bot Framework activity this surface reads: the fields the routing, the
// reply and the token's serviceUrl check need, and nothing the protocol carries beyond
// them — an activity the model does not name here arrives with the fields ignored, not
// refused.
@JsonIgnoreProperties(ignoreUnknown = true)
public record TeamsActivity(String type, String id, String serviceUrl, String channelId, ChannelAccount from,
		ChannelAccount recipient, ConversationAccount conversation, String text, String name, JsonNode value,
		String replyToId, List<ChannelAccount> membersAdded, List<ChannelAccount> membersRemoved) {

	// The text a run reads: a team message wraps each mention in an <at> tag, and the
	// engine's prompt has no use for the markup around a name.
	String textForRun() {
		return (this.text != null) ? this.text.replaceAll("<at>[^<]*</at>", "").trim() : null;
	}

	// A conversationUpdate names the bot in its recipient; the event added it when the
	// bot's own id stands among the members added.
	boolean botWasAdded() {
		if ((this.membersAdded == null) || (this.recipient == null) || (this.recipient.id() == null)) {
			return false;
		}
		return this.membersAdded.stream().anyMatch((member) -> this.recipient.id().equals(member.id()));
	}

	// A member other than the bot was added — a participant owed Article 50's disclosure
	// at their first interaction with the bot, though the bot was already in the room.
	boolean participantWasAdded() {
		if ((this.membersAdded == null) || (this.recipient == null) || (this.recipient.id() == null)) {
			return false;
		}
		return this.membersAdded.stream().anyMatch((member) -> !this.recipient.id().equals(member.id()));
	}

	// The bot's display name for the disclosure's [Bot Name] token: its own added account
	// when the update added it, else the recipient the update names as the bot.
	String botName() {
		if (this.recipient == null) {
			return null;
		}
		if ((this.membersAdded != null) && (this.recipient.id() != null)) {
			var own = this.membersAdded.stream()
				.filter((member) -> this.recipient.id().equals(member.id()))
				.map(ChannelAccount::name)
				.filter((name) -> name != null)
				.findFirst();
			if (own.isPresent()) {
				return own.get();
			}
		}
		return this.recipient.name();
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record ChannelAccount(String id, String name, String aadObjectId) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record ConversationAccount(String id, String name, String conversationType, Boolean isGroup) {
	}

}
