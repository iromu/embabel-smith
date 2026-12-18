/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.observe;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import tools.jackson.databind.JsonNode;

/**
 * One run's observed flow, advanced by the platform's event stream: the plan's steps and
 * their states as events land, the progress counters and elapsed time derived from them,
 * and the failure signals the classifier marks.
 *
 * @author Ivan Rodriguez
 */
public class RunFlow {

	private static final String PENDING = "pending";

	private static final String RUNNING = "running";

	private static final String COMPLETED = "completed";

	private static final String FAILED = "failed";

	private final String runId;

	private final List<RunSignal> signals = new CopyOnWriteArrayList<>();

	private final Map<String, String> stepStates = new LinkedHashMap<>();

	private String goal;

	private String status = "observing";

	private boolean terminal;

	private Instant startedAt;

	private Instant updatedAt;

	private List<String> planSteps = List.of();

	public RunFlow(String runId) {
		this.runId = runId;
	}

	public synchronized void applyEvent(JsonNode event) {
		String type = event.path("type").asText("");
		Instant timestamp = instantOf(event);
		switch (type) {
			case "AgentProcessCreationEvent" -> {
				this.startedAt = timestamp;
				this.status = "running";
			}
			case "AgentProcessPlanFormulatedEvent" -> {
				this.planSteps = namesOf(event.path("plan").path("actions"));
				for (String step : this.planSteps) {
					this.stepStates.putIfAbsent(step, PENDING);
				}
			}
			case "ActionExecutionStartEvent" -> markStep(actionName(event), RUNNING);
			case "ActionExecutionResultEvent" -> markResult(event);
			case "GoalAchievedEvent" -> {
				String achieved = event.path("goal").path("name").asText(null);
				if (achieved != null) {
					this.goal = achieved;
				}
			}
			case "AgentProcessCompletedEvent" -> finish("completed");
			case "AgentProcessFailedEvent" -> finish("failed");
			case "AgentProcessTerminatedEvent" -> finish("terminated");
			default -> {
			}
		}
		FailureSignalClassifier.fromEvent(event).ifPresent(this::addSignal);
		this.updatedAt = ((timestamp != null) ? timestamp : Instant.now());
	}

	public synchronized void addSignal(RunSignal signal) {
		if (!this.signals.contains(signal)) {
			this.signals.add(signal);
		}
	}

	// The listing's own verdict for a run the stream never carried — a refusal above all
	// —
	// seeded before any event lands.
	public synchronized void markRefused(String goal, Instant startedAt) {
		this.goal = goal;
		this.startedAt = startedAt;
		finish("refused");
	}

	public synchronized void markTerminal(String status, String goal, Instant startedAt) {
		this.goal = goal;
		if (this.startedAt == null) {
			this.startedAt = startedAt;
		}
		finish(status);
	}

	// A finished run's path is recorded by the runtime's trace store: seeding it keeps
	// the canvas carrying the run's steps instead of an empty stage. The states are the
	// trace's own — completed or failed — which are the canvas's states.
	public synchronized void seedSteps(Map<String, String> states) {
		this.planSteps = List.copyOf(states.keySet());
		this.stepStates.putAll(states);
	}

	public synchronized boolean hasSteps() {
		return !this.stepStates.isEmpty();
	}

	public synchronized RunFlowView snapshot(boolean live) {
		int completed = 0;
		List<RunFlowView.StepView> steps = new ArrayList<>();
		for (Map.Entry<String, String> step : this.stepStates.entrySet()) {
			steps.add(new RunFlowView.StepView(step.getKey(), step.getValue()));
			if (COMPLETED.equals(step.getValue())) {
				completed++;
			}
		}
		long elapsed = elapsedMillis();
		return new RunFlowView(this.runId, this.goal, this.status, List.copyOf(steps), completed, this.planSteps.size(),
				elapsed, List.copyOf(this.signals), live);
	}

	public synchronized boolean isTerminal() {
		return this.terminal;
	}

	// A plan's steps land in stepStates on formulation, so stepStates and signals cover
	// everything the flow learned; an empty flow is one no event or seed ever taught.
	public synchronized boolean isEmpty() {
		return this.stepStates.isEmpty() && this.signals.isEmpty();
	}

	private void markResult(JsonNode event) {
		String statusCode = event.path("actionStatus").path("status").asText("");
		String step = actionName(event);
		if ("SUCCEEDED".equals(statusCode)) {
			markStep(step, COMPLETED);
		}
		else if ("FAILED".equals(statusCode)) {
			markStep(step, FAILED);
		}
	}

	private void markStep(String step, String state) {
		if (step != null) {
			this.stepStates.put(step, state);
		}
	}

	private void finish(String status) {
		this.status = status;
		this.terminal = true;
	}

	private long elapsedMillis() {
		if (this.startedAt == null) {
			return 0;
		}
		Instant end = this.terminal ? this.updatedAt : Instant.now();
		// A seeded verdict carries no event timestamp, so elapsed stays unknown.
		return ((end != null) ? Math.max(0, end.toEpochMilli() - this.startedAt.toEpochMilli()) : 0);
	}

	private static String actionName(JsonNode event) {
		String name = event.path("action").path("name").asText(null);
		return ((name != null) ? name : event.path("action").path("id").asText(null));
	}

	private static List<String> namesOf(JsonNode array) {
		List<String> names = new ArrayList<>();
		for (JsonNode element : array) {
			String name = element.path("name").asText(null);
			names.add((name != null) ? name : element.path("id").asText("step"));
		}
		return List.copyOf(names);
	}

	private static Instant instantOf(JsonNode event) {
		String timestamp = event.path("timestamp").asText(null);
		try {
			return (timestamp != null) ? Instant.parse(timestamp) : null;
		}
		catch (RuntimeException ex) {
			return null;
		}
	}

}
