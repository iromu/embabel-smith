/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.rest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.iromu.embabel.smith.builder.lifecycle.LifecycleState;
import org.iromu.embabel.smith.builder.retrieval.LexicalScorer;
import org.iromu.embabel.smith.builder.retrieval.RetrievalCuration;
import org.iromu.embabel.smith.builder.retrieval.SpecEntries;
import org.iromu.embabel.smith.builder.retrieval.SpecEntry;
import org.iromu.embabel.smith.builder.retrieval.SpecRanker;
import org.iromu.embabel.smith.common.model.AgentSpec;
import org.iromu.embabel.smith.studio.rest.dto.PackInfo;
import org.iromu.embabel.smith.studio.rest.dto.RetrieveRequest;
import org.iromu.embabel.smith.studio.rest.dto.RetrieveResponse;
import org.iromu.embabel.smith.studio.rest.dto.RetrieveResult;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RetrieveController {

	/**
	 * The one scorer that ships. Naming it here keeps the seam a one-method interface.
	 */
	private static final String SCORER_NAME = "lexical";

	/** What a pack with no lifecycle sidecar reports its state as. */
	private static final String NO_STATE = "UNKNOWN";

	private final SourceService sourceService;

	private final SpecRanker ranker;

	private final RetrievalCuration curation;

	public RetrieveController(SourceService sourceService) {
		this.sourceService = sourceService;
		this.ranker = new SpecRanker(new LexicalScorer());
		this.curation = new RetrievalCuration();
	}

	@PostMapping("/api/retrieve")
	public RetrieveResponse retrieve(@RequestBody RetrieveRequest request) {
		if (request.source() == null || request.source().isBlank()) {
			return RetrieveResponse.error("No source selected; pick one to search.");
		}
		try {
			List<SpecEntry> entries = new ArrayList<>();
			Map<String, LifecycleState> states = new LinkedHashMap<>();
			for (PackInfo pack : this.sourceService.listPacks(request.source())) {
				AgentSpec read = readOrNull(request.source(), pack.name());
				if (read != null) {
					entries.add(SpecEntries.of(read));
					states.put(pack.name(), parseState(pack.lifecycleState()));
				}
			}
			List<RetrieveResult> results = this.curation
				.curate(this.ranker.rank(request.query(), entries, entries.size()), (entry) -> states.get(entry.name()),
						request.effectiveK())
				.stream()
				.map((scored) -> toResult(scored, states))
				.toList();
			return RetrieveResponse.ok(SCORER_NAME, results);
		}
		catch (Exception ex) {
			String message = (ex.getMessage() == null) ? ex.toString() : ex.getMessage();
			return RetrieveResponse.error("Retrieve failed: " + message);
		}
	}

	private AgentSpec readOrNull(String source, String packName) {
		try {
			return this.sourceService.readPack(source, packName);
		}
		catch (RuntimeException ex) {
			return null;
		}
	}

	private static RetrieveResult toResult(SpecRanker.ScoredEntry scored, Map<String, LifecycleState> states) {
		SpecEntry entry = scored.entry();
		LifecycleState state = states.get(entry.name());
		return new RetrieveResult(entry.name(), entry.description(), scored.score(), entry.outputType(),
				(state != null) ? state.name() : NO_STATE);
	}

	private static LifecycleState parseState(String stateName) {
		if (stateName == null || stateName.isBlank()) {
			return null;
		}
		try {
			return LifecycleState.valueOf(stateName);
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}

}
