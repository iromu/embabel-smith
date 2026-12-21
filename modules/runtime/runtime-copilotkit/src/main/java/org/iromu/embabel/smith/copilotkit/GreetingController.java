/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.copilotkit;

import java.util.concurrent.ThreadLocalRandom;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class GreetingController {

	private final CopilotKitChatProperties chat;

	public GreetingController(CopilotKitChatProperties chat) {
		this.chat = chat;
	}

	// One random sentence per call: the page asks once on load, so a visitor sees one
	// greeting per page. An empty or unconfigured list answers empty, and the chat
	// keeps its own default greeting.
	@GetMapping(value = "/api/greeting", produces = MediaType.TEXT_PLAIN_VALUE)
	public String greeting() {
		var configured = this.chat.greetings();
		if (configured == null) {
			return "";
		}
		var options = configured.stream()
			.filter((option) -> option != null && !option.isBlank())
			.map(String::trim)
			.toList();
		return options.isEmpty() ? "" : options.get(ThreadLocalRandom.current().nextInt(options.size()));
	}

}
