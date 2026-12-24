/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

// The Adaptive Card JSON this surface sends. Teams and the Agents Playground render the
// card with their own renderer — the same technology Teams uses — so the module builds
// the card's JSON and never renders anything itself.
final class AdaptiveCards {

	static final String CONTENT_TYPE = "application/vnd.microsoft.card.adaptive";

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private AdaptiveCards() {
	}

	// One wrapped text block: the reply the engine produced, carried in the card the
	// channel renders.
	static ObjectNode replyCard(String text) {
		var card = MAPPER.createObjectNode();
		card.put("type", "AdaptiveCard");
		card.put("$schema", "http://adaptivecards.io/schemas/adaptive-card.json");
		card.put("version", "1.5");
		var block = card.putArray("body").addObject();
		block.put("type", "TextBlock");
		block.put("text", text);
		block.put("wrap", true);
		return card;
	}

	static ObjectNode attachment(ObjectNode card) {
		var attachment = MAPPER.createObjectNode();
		attachment.put("contentType", CONTENT_TYPE);
		attachment.set("content", card);
		return attachment;
	}

}
