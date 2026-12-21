/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.iromu.embabel.smith.runtime.a2ui.LayoutDocuments;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// The page's own chrome: the layout document and the greeting, and the readiness probe.
// The run traffic is not here — every run crosses the module's A2A leg, and the goals the
// page offers travel on the agent card's skill list.
@RestController
public class A2uiController {

	// The emitter's Jackson 2 nodes serialize as beans under Boot 4's Jackson 3;
	// convertValue normalizes them.
	private static final ObjectMapper MAPPER = new ObjectMapper();

	private final A2uiSourceSkills skills;

	private final GreetingsProperties greetings;

	private final String sourceUri;

	private final String layoutSpec;

	private final LayoutDocuments layouts;

	public A2uiController(A2uiSourceSkills skills, EmbabelSmithProperties settings, GreetingsProperties greetings) {
		this.skills = skills;
		this.greetings = greetings;
		this.sourceUri = settings.sourceOr("");
		this.layoutSpec = settings.layoutOr("chat");
		this.layouts = new LayoutDocuments(this.layoutSpec);
	}

	// The shell the page renders: the runtime's layout property names the built-in chat
	// or points at a document, and this serves that document. The page's shell renderer
	// reads the roles out of it, so the shell's shape is data, not a compiled component.
	@GetMapping("/api/layout")
	public Map<String, Object> layout() {
		return Map.of("layout", this.layoutSpec, "greeting", this.greeting(), "surface",
				MAPPER.convertValue(this.layouts.document(), Object.class));
	}

	private String greeting() {
		var sentences = this.greetings.greetings();
		return sentences.get(ThreadLocalRandom.current().nextInt(sentences.size()));
	}

	@GetMapping("/api/status")
	public Status status() {
		boolean readable;
		try {
			this.skills.skills();
			readable = true;
		}
		catch (RuntimeException ex) {
			readable = false;
		}
		return new Status("UP", this.sourceUri, readable);
	}

	record Status(String status, String source, boolean sourceReadable) {
	}

}
