/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.embabel.smith.a2a.RunBackedA2ARequestHandler;
import com.embabel.smith.common.io.AgentSpecReader;
import com.embabel.smith.common.model.AgentSpec;
import com.embabel.smith.runtime.AgentSpecRunService;
import com.embabel.smith.runtime.core.LifecycleSidecar;
import com.embabel.smith.runtime.core.TrustTier;
import com.embabel.smith.runtime.core.TrustTierPolicy;
import com.embabel.smith.specsource.ResolvedSpec;
import com.embabel.smith.specsource.ResolvedSpecSource;
import com.embabel.smith.specsource.SpecSource;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The endpoint the surface page talks to, on the module's own address.
 * {@code GET /api/run} runs the goal the page asks for through the run service the module
 * runs in-process, and returns the emitter's wire messages for that run — the array the
 * page feeds to the renderer's processor; {@code GET /api/goals} offers the goals the
 * deployment would accept, filtered by the checks a run applies, so the page cannot offer
 * what the module would refuse. The request is same-origin: the page and this controller
 * are served by the one module, so no cross-origin configuration exists anywhere.
 *
 * <p>
 * The goal, its input and the tier are parameters of the request, not of this class: the
 * surface renders a run of any installed pack, and which pack, which goal and which tier
 * are the deployment's and the caller's, read from the environment and the query. The
 * emitter is a pure function of the run's trace and the pack's declaration, so a
 * rendering adds no model call of its own.
 *
 * @author Ivan Rodriguez
 */
@RestController
public class A2uiController {

	// The emitter composes Jackson 2 nodes (smith-common's line), but Spring Boot 4
	// renders
	// responses with Jackson 3, which does not recognise a Jackson 2 node and would
	// serialize
	// it as a bean. convertValue hands Jackson 3 a plain structure it serializes
	// natively.
	private static final ObjectMapper MAPPER = new ObjectMapper();

	private final A2uiEmitter emitter = new A2uiEmitter();

	private final TrustTierPolicy tierPolicy = new TrustTierPolicy();

	private final AgentSpecRunService runService;

	private final String sourceUri;

	private final TrustTier tier;

	// Only a successful read is cached, and never in the constructor: see goals().
	private volatile List<String> cachedGoals;

	/**
	 * Binds the run the controller drives: the service that executes it, the spec source
	 * it reads, and the tier it executes under. The source is relative because a
	 * {@code folder:} source resolves against the process's working directory, which is
	 * this module's directory under both {@code spring-boot:run} and the test JVM.
	 * @param runService the product run service that executes the goal
	 * @param sourceUri the spec source the runs execute against
	 * @param trustTier the tier every run executes under
	 */
	public A2uiController(AgentSpecRunService runService,
			@Value("${smith.a2ui.source:folder:../../agent-specs}") String sourceUri,
			@Value("${smith.a2ui.trust-tier:HIGH}") String trustTier) {
		this.runService = runService;
		this.sourceUri = sourceUri;
		this.tier = TrustTier.valueOf(trustTier.toUpperCase(Locale.ROOT));
	}

	/**
	 * The goal names this deployment would accept, read from the configured source and
	 * filtered by the same per-pack checks a run applies: a pack whose lifecycle state is
	 * retired is out of the library, and a pack declaring a tool group the tier does not
	 * allow is refused before it executes — so the page never offers a goal whose run
	 * this module would refuse.
	 *
	 * <p>
	 * The source is resolved and read lazily, on the first call: not in the constructor,
	 * or a source unreachable at startup would fail a boot that has nothing to do with
	 * it, and not per request, or a {@code git:} source would re-clone on every page
	 * load. Only success is cached — a source briefly unreachable must not leave the
	 * endpoint permanently unable to offer its goals.
	 * @return the exported goal names, one per pack this deployment would accept
	 * @throws IllegalStateException when the configured source cannot be read, naming it
	 */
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

	/**
	 * The wire messages for one run of the source's goal, rendered by the emitter from
	 * the run's trace record. A pack that declares nothing renders through the fallback;
	 * a declaring pack renders the flow it names.
	 * @param goal the goal to run, or empty for the source's single exported goal
	 * @param input the input bound to the goal's {@code UserInput}, or empty
	 * @return the createSurface, updateComponents and updateDataModel messages for the
	 * run
	 */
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

	/**
	 * The wire messages for the new run a dispatched action starts. The action's message
	 * and resolved context become the run's input; the goal and planner travel under the
	 * metadata keys the A2A handler already reads, so a source exporting several goals
	 * can name the one to run. A submission is always a new run, never a resume of the
	 * run that produced the surface.
	 * @param request the dispatched action and its resolved context
	 * @return the new run's createSurface, updateComponents and updateDataModel messages
	 */
	@PostMapping("/api/action")
	public Object action(@RequestBody ActionRequest request) {
		String goal = metadataValue(request.metadata(), RunBackedA2ARequestHandler.GOAL_KEY);
		String planner = metadataValue(request.metadata(), RunBackedA2ARequestHandler.PLANNER_KEY);
		String input = inputFrom(request.userMessage(), request.context());
		var result = this.runService.run(this.sourceUri, goal, input, planner, this.tier);
		return MAPPER.convertValue(
				this.emitter.emit(result.trace(), result.presentation(), MAPPER.valueToTree(result.output())),
				Object.class);
	}

	/**
	 * The deployment's readiness, reported rather than raised: a health probe or a page
	 * can name a misconfigured spec source here instead of discovering it through a
	 * failed run the way {@code /api/goals} would. The status answers 200 whenever the
	 * host serves, with or without a model endpoint.
	 * @return the host status, the configured source and whether that source reads
	 */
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
