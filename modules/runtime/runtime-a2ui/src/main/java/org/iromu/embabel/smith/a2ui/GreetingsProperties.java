/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "embabel-smith")
public record GreetingsProperties(List<String> greetings) {

	private static final List<String> DEFAULTS = List.of("How can I help you today?", "Ready when you are",
			"What's on your mind today?");

	public GreetingsProperties {
		var cleaned = new ArrayList<String>();
		if (greetings != null) {
			for (String greeting : greetings) {
				if (greeting != null && !greeting.isBlank()) {
					cleaned.add(greeting.trim());
				}
			}
		}
		greetings = cleaned.isEmpty() ? DEFAULTS : List.copyOf(cleaned);
	}

}
