/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import com.embabel.agent.a2a.server.AgentCardHandler;
import com.hubspot.jinjava.Jinjava;
import com.hubspot.jinjava.JinjavaConfig;
import io.a2a.spec.AgentCard;
import io.a2a.spec.AgentSkill;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// The root answers the person arriving in a browser from a template file, the way the a2ui
// surface renders its wire messages; the machine-readable card stays at the well-known paths.
@RestController
class AgentCardPageController {

	private static final String TEMPLATE = "a2a/agent-card.jinja";

	private static final Jinjava JINJA = jinja();

	private final AgentCardHandler cardHandler;

	AgentCardPageController(AgentCardHandler cardHandler) {
		this.cardHandler = cardHandler;
	}

	@GetMapping("/")
	ResponseEntity<String> agentCardPage(HttpServletRequest request) {
		var card = this.cardHandler.agentCard(request.getScheme(), request.getServerName(), request.getServerPort());
		return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).body(render(card));
	}

	private static String render(AgentCard card) {
		var context = new LinkedHashMap<String, Object>();
		context.put("name", card.name());
		context.put("description", card.description());
		context.put("url", card.url());
		context.put("protocolVersion", card.protocolVersion());
		context.put("version", card.version());
		context.put("provider", card.provider().organization());
		context.put("providerUrl", card.provider().url());
		context.put("cardPath", "/" + A2aConfiguration.ENDPOINT_PATH + "/.well-known/agent.json");
		context.put("skills", card.skills().stream().map(AgentCardPageController::skill).toList());
		return JINJA.render(template(), context);
	}

	private static Map<String, Object> skill(AgentSkill skill) {
		var context = new LinkedHashMap<String, Object>();
		context.put("name", skill.name());
		context.put("description", skill.description());
		return context;
	}

	private static String template() {
		try (var stream = AgentCardPageController.class.getClassLoader().getResourceAsStream(TEMPLATE)) {
			if (stream == null) {
				throw new IllegalStateException(
						"the agent card template '" + TEMPLATE + "' is absent from the classpath");
			}
			return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new IllegalStateException("the agent card template could not be read", ex);
		}
	}

	private static Jinjava jinja() {
		var config = JinjavaConfig.newBuilder().withFailOnUnknownTokens(true).build();
		return new Jinjava(config);
	}

}
