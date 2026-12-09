/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import java.util.Locale;
import java.util.Map;

import com.embabel.smith.runtime.AgentSpecRunService;
import com.embabel.smith.runtime.core.TrustTier;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The two endpoints the showcase page talks to, on top of the platform's own
 * introspection controllers the webmvc starter registers.
 *
 * <p>
 * {@code GET /api/showcase} returns the wire messages for the full Basic Catalog
 * showcase. {@code POST /api/action} runs the goal the submitted action asks for — the
 * topic-brief AgentSpec through the product's run service, against the configured model
 * endpoint — and the detail flow renders that run's real trace back into the page. A
 * submission is a new run, never a resume of the one that produced the form.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class ShowcaseController {

	// The emitter composes Jackson 2 nodes (smith-common's line), but Spring Boot 4
	// renders responses with Jackson 3, which does not recognise a Jackson 2 node and
	// would serialize it as a bean. convertValue hands Jackson 3 a plain structure it
	// serializes natively.
	private static final ObjectMapper MAPPER = new ObjectMapper();

	private final A2uiEmitter emitter = new A2uiEmitter();

	private final CatalogShowcase showcase = new CatalogShowcase();

	private final AgentSpecRunService runService;

	private final String sourceUri;

	private final TrustTier tier;

	/**
	 * Binds the run the controller drives: the service that executes it, the spec source
	 * it reads, and the tier it executes under. The source is relative because a
	 * {@code folder:} source resolves against the process's working directory, which is
	 * this module's directory under both {@code spring-boot:run} and the test JVM.
	 * @param runService the product run service that executes the submitted goal
	 * @param sourceUri the spec source the runs execute against
	 * @param trustTier the tier every run executes under
	 */
	public ShowcaseController(AgentSpecRunService runService,
			@Value("${smith.a2ui.source:folder:../../agent-specs}") String sourceUri,
			@Value("${smith.a2ui.trust-tier:HIGH}") String trustTier) {
		this.runService = runService;
		this.sourceUri = sourceUri;
		this.tier = TrustTier.valueOf(trustTier.toUpperCase(Locale.ROOT));
	}

	/**
	 * The showcase surface's wire messages.
	 * @return the createSurface, updateComponents and updateDataModel messages for the
	 * showcase
	 */
	@GetMapping("/api/showcase")
	public Object showcase() {
		return MAPPER.convertValue(this.showcase.messages(), Object.class);
	}

	/**
	 * The follow-up run a submitted action starts, as the detail surface that renders it.
	 * @param request the dispatched action and its resolved context
	 * @return the follow-up run's wire messages, or {@code 400} when the action is not a
	 * submission
	 */
	@PostMapping("/api/action")
	public Object action(@RequestBody ActionRequest request) {
		var context = (request.context() != null) ? request.context() : Map.<String, String>of();
		var followUp = this.emitter.followUpFrom(request.action(), context);
		if (followUp.isEmpty()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"action '" + request.action() + "' does not start a run");
		}
		var run = followUp.get();
		var result = this.runService.run(this.sourceUri, run.goal(), run.input(), null, this.tier);
		// The full goal output, not the trace's excerpt: the detail surface shows the
		// brief the run produced, and the excerpt would cut it at 500 characters.
		return MAPPER.convertValue(this.emitter.emit(result.trace(), new Presentation("detail", Map.of()),
				MAPPER.valueToTree(result.output())), Object.class);
	}

}
