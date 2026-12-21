/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.observe;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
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

	// The window the flow gauge reads over: event arrivals older than this have left
	// the gauge by the time the next snapshot is served.
	private static final Duration EVENT_WINDOW = Duration.ofSeconds(60);

	private final String runId;

	private final List<RunSignal> signals = new CopyOnWriteArrayList<>();

	private final Map<String, String> stepStates = new LinkedHashMap<>();

	// Each step's start and end as offsets from the run's start, when the stream or the
	// trace carried the time — what the timeline draws its bars from.
	private final Map<String, Long> stepStartMillis = new LinkedHashMap<>();

	private final Map<String, Long> stepEndMillis = new LinkedHashMap<>();

	// Event arrival times, oldest first — what the stream taught the flow, and when.
	private final Deque<Instant> eventArrivals = new ArrayDeque<>();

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
			case "ActionExecutionStartEvent" -> markStart(actionName(event), timestamp);
			case "ActionExecutionResultEvent" -> markResult(event, timestamp);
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
		// The gauge reads arrivals — when information reached the admin — not the
		// event's own timestamp, which can lag the stream behind it.
		Instant arrival = Instant.now();
		this.eventArrivals.addLast(arrival);
		trimArrivals();
		this.updatedAt = ((timestamp != null) ? timestamp : Instant.now());
	}

	public synchronized void addSignal(RunSignal signal) {
		if (!this.signals.contains(signal)) {
			this.signals.add(signal);
		}
	}

	// The listing's own goal for a run in progress, seeded before the stream teaches
	// the flow which goal it runs; a later GoalAchievedEvent refines it.
	public synchronized void markRunning(String goal, Instant startedAt) {
		if (this.goal == null) {
			this.goal = goal;
		}
		if (this.startedAt == null) {
			this.startedAt = startedAt;
		}
		this.status = RUNNING;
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
	// trace's own — completed or failed — and the trace carries no start time, so the
	// seed carries the step offsets the caller stacked from the recorded durations.
	public synchronized void seedSteps(List<StepSeed> seeds) {
		this.planSteps = seeds.stream().map(StepSeed::name).toList();
		for (StepSeed seed : seeds) {
			this.stepStates.put(seed.name(), seed.state());
			if (seed.startMillis() != null) {
				this.stepStartMillis.put(seed.name(), seed.startMillis());
			}
			if (seed.endMillis() != null) {
				this.stepEndMillis.put(seed.name(), seed.endMillis());
			}
		}
	}

	public synchronized boolean hasSteps() {
		return !this.stepStates.isEmpty();
	}

	public synchronized RunFlowView snapshot(boolean live) {
		trimArrivals();
		int completed = 0;
		List<RunFlowView.StepView> steps = new ArrayList<>();
		for (Map.Entry<String, String> step : this.stepStates.entrySet()) {
			steps.add(new RunFlowView.StepView(step.getKey(), step.getValue(), this.stepStartMillis.get(step.getKey()),
					this.stepEndMillis.get(step.getKey())));
			if (COMPLETED.equals(step.getValue())) {
				completed++;
			}
		}
		long elapsed = elapsedMillis();
		return new RunFlowView(this.runId, this.goal, this.status, List.copyOf(steps), completed, this.planSteps.size(),
				elapsed, List.copyOf(this.signals), live, this.eventArrivals.size(), this.eventArrivals.peekLast());
	}

	public synchronized boolean isTerminal() {
		return this.terminal;
	}

	// A plan's steps land in stepStates on formulation, so stepStates and signals cover
	// everything the flow learned; an empty flow is one no event or seed ever taught.
	public synchronized boolean isEmpty() {
		return this.stepStates.isEmpty() && this.signals.isEmpty();
	}

	private void markResult(JsonNode event, Instant timestamp) {
		String statusCode = event.path("actionStatus").path("status").asText("");
		String step = actionName(event);
		if ("SUCCEEDED".equals(statusCode)) {
			markStep(step, COMPLETED);
			markEnd(step, timestamp);
		}
		else if ("FAILED".equals(statusCode)) {
			markStep(step, FAILED);
			markEnd(step, timestamp);
		}
	}

	private void markStart(String step, Instant timestamp) {
		markStep(step, RUNNING);
		markOffset(this.stepStartMillis, step, timestamp);
	}

	private void markEnd(String step, Instant timestamp) {
		markOffset(this.stepEndMillis, step, timestamp);
	}

	private void markOffset(Map<String, Long> target, String step, Instant timestamp) {
		if (step == null) {
			return;
		}
		Long offset = offsetOf((timestamp != null) ? timestamp : Instant.now());
		if (offset != null) {
			target.put(step, offset);
		}
	}

	// The offset of a moment from the run's start — null while the start itself is
	// unknown, which is the seeded verdict's case.
	private Long offsetOf(Instant at) {
		if (this.startedAt == null) {
			return null;
		}
		return Math.max(0, at.toEpochMilli() - this.startedAt.toEpochMilli());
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

	private void trimArrivals() {
		Instant cutoff = Instant.now().minus(EVENT_WINDOW);
		while (!this.eventArrivals.isEmpty() && this.eventArrivals.peekFirst().isBefore(cutoff)) {
			this.eventArrivals.removeFirst();
		}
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

	/**
	 * One seeded step: its state and, when the trace carried the durations, its offsets.
	 */
	public record StepSeed(String name, String state, Long startMillis, Long endMillis) {
	}

}
