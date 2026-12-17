/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.iromu.embabel.smith.runtime.AgentSpecRunService;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.core.LifecycleSidecar;
import org.iromu.embabel.smith.runtime.core.TrustTier;
import org.iromu.embabel.smith.runtime.core.TrustTierPolicy;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpec;
import org.iromu.embabel.smith.specsource.ResolvedSpecSource;
import org.iromu.embabel.smith.specsource.SpecSource;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// Page and controller share the one module's address, so no cross-origin configuration exists anywhere.
@RestController
public class A2uiController {

	// The emitter's Jackson 2 nodes serialize as beans under Boot 4's Jackson 3;
	// convertValue normalizes them.
	private static final ObjectMapper MAPPER = new ObjectMapper();

	// The metadata keys a run request carries its goal and planner under. These mirror
	// the
	// A2A surface's keys so the same request shape drives either surface; a2ui and the
	// A2A
	// surface share no dependency, so the values are restated rather than imported.
	private static final String GOAL_KEY = "goal";

	private static final String PLANNER_KEY = "planner";

	private final A2uiEmitter emitter = new A2uiEmitter();

	private final TrustTierPolicy tierPolicy = new TrustTierPolicy();

	private final AgentSpecRunService runService;

	private final String sourceUri;

	private final TrustTier tier;

	private final String layoutSpec;

	private final LayoutDocuments layouts;

	// Only a successful read is cached, and never in the constructor: see goals().
	private volatile List<String> cachedGoals;

	public A2uiController(AgentSpecRunService runService, EmbabelSmithProperties settings) {
		this.runService = runService;
		this.sourceUri = settings.sourceOr("");
		this.tier = TrustTier.valueOf(settings.trustTierOr("HIGH").toUpperCase(Locale.ROOT));
		this.layoutSpec = settings.layoutOr("chat");
		this.layouts = new LayoutDocuments(this.layoutSpec);
	}

	// The shell the page renders: the runtime's layout property names the built-in chat
	// or
	// points at a document, and this serves that document. The page's shell renderer
	// reads
	// the roles out of it, so the shell's shape is data, not a compiled component.
	@GetMapping("/api/layout")
	public Map<String, Object> layout() {
		return Map.of("layout", this.layoutSpec, "surface", MAPPER.convertValue(this.layouts.document(), Object.class));
	}

	// Offers only what a run would accept: the same lifecycle and tier checks a run
	// applies.
	@GetMapping("/api/goals")
	public List<String> goals() {
		List<String> goals = this.cachedGoals;
		if (goals == null) {
			goals = readGoals();
			this.cachedGoals = goals;
		}
		return goals;
	}

	private List<String> readGoals() {
		AgentSpecReader reader = new AgentSpecReader();
		List<String> goals = new ArrayList<>();
		try {
			ResolvedSpecSource source = SpecSource.parse(this.sourceUri).resolve();
			for (ResolvedSpec pack : source.packs()) {
				// The exclusion RuntimeCore.ingest applies before a pack is ever read.
				if (LifecycleSidecar.retired(pack.root())) {
					continue;
				}
				AgentSpec spec = reader.read(pack.root());
				if (this.tierPolicy.declaredToolGroups(spec).stream().allMatch(this.tier::allows)) {
					goals.add(spec.goal().name());
				}
			}
			return List.copyOf(goals);
		}
		catch (IOException | RuntimeException ex) {
			throw new IllegalStateException("Cannot read the spec source '" + this.sourceUri + "' to offer the goals",
					ex);
		}
	}

	@GetMapping("/api/run")
	public Object run(@RequestParam(name = "goal", required = false, defaultValue = "") String goal,
			@RequestParam(name = "input", required = false, defaultValue = "") String input) {
		String effectiveGoal = goal.isBlank() ? null : goal;
		String effectiveInput = input.isBlank() ? null : input;
		var result = this.runService.run(this.sourceUri, effectiveGoal, effectiveInput, null, this.tier);
		// The full goal output, not the trace's excerpt, so the surface shows what the
		// run produced rather than a cut of it.
		return MAPPER.convertValue(
				this.emitter.emit(result.trace(), result.presentation(), MAPPER.valueToTree(result.output())),
				Object.class);
	}

	// A submission always starts a new run, never a resume of the run that produced the
	// surface.
	@PostMapping("/api/action")
	public Object action(@RequestBody ActionRequest request) {
		String goal = metadataValue(request.metadata(), GOAL_KEY);
		String planner = metadataValue(request.metadata(), PLANNER_KEY);
		String input = inputFrom(request.userMessage(), request.context());
		var result = this.runService.run(this.sourceUri, goal, input, planner, this.tier);
		return MAPPER.convertValue(
				this.emitter.emit(result.trace(), result.presentation(), MAPPER.valueToTree(result.output())),
				Object.class);
	}

	@GetMapping("/api/status")
	public Status status() {
		boolean readable;
		try {
			readGoals();
			readable = true;
		}
		catch (RuntimeException ex) {
			readable = false;
		}
		return new Status("UP", this.sourceUri, readable);
	}

	private static String metadataValue(Map<String, String> metadata, String key) {
		return (metadata != null) ? metadata.get(key) : null;
	}

	private static String inputFrom(String userMessage, Map<String, String> context) {
		var parts = new ArrayList<String>();
		if (userMessage != null && !userMessage.isBlank()) {
			parts.add(userMessage.trim());
		}
		if (context != null) {
			context.entrySet()
				.stream()
				.sorted(Map.Entry.comparingByKey())
				.map((entry) -> entry.getKey() + ": " + entry.getValue())
				.forEach(parts::add);
		}
		return parts.isEmpty() ? null : String.join("\n", parts);
	}

	record Status(String status, String source, boolean sourceReadable) {
	}

}
