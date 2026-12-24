/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.demo;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import org.iromu.embabel.smith.admin.client.RunEntry;
import org.iromu.embabel.smith.admin.client.RunStatus;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * The demo mode's scripted agent: a run that needs no LLM and plays itself. A seeded
 * history gives the listing and the boards something to read, and one run at a time walks
 * a five-step plan at human pace — start, progress ticks, result — so the canvas, the
 * timeline and the gauges all have information flowing to show.
 *
 * @author Ivan Rodriguez
 */
@Component
@ConditionalOnProperty(prefix = "embabel-smith.admin", name = "demo.enabled", havingValue = "true")
public class DemoRunScript {

	public static final String RUNTIME_ID = "demo-agent";

	public static final String GOAL = "briefDone";

	private static final List<DemoStep> SCRIPT = List.of(new DemoStep("loadBrief", "completed", 2000),
			new DemoStep("researchContext", "completed", 4000), new DemoStep("draftOutline", "completed", 6000),
			new DemoStep("renderSpec", "completed", 3000), new DemoStep("publish", "completed", 2000));

	// The plan a scripted run formulates: the same five actions the trace records.
	private static final List<DemoStep> PLAN = SCRIPT;

	private static final List<String> ACTIONS = PLAN.stream().map(DemoStep::name).toList();

	private static final long STEP_GAP_MILLIS = 300;

	private static final long PROGRESS_TICK_MILLIS = 3000;

	private final Deque<DemoRun> history = new ArrayDeque<>();

	private DemoRun current;

	private List<ScheduledEvent> schedule = List.of();

	private final AtomicInteger nextRun = new AtomicInteger(41);

	private boolean started;

	@EventListener(ApplicationReadyEvent.class)
	public synchronized void start() {
		if (this.started) {
			return;
		}
		this.started = true;
		seedHistory();
		beginRun();
		Thread worker = new Thread(this::loop, "demo-script");
		worker.setDaemon(true);
		worker.start();
	}

	public synchronized List<RunEntry> listing() {
		List<RunEntry> runs = new ArrayList<>();
		for (DemoRun run : this.history) {
			runs.add(new RunEntry(run.runId(), run.goal(), run.status(), run.startedAt(), run.refusalReason()));
		}
		if (this.current != null) {
			runs.add(new RunEntry(this.current.runId(), this.current.goal(), RunStatus.RUNNING,
					this.current.startedAt(), null));
		}
		return runs;
	}

	public synchronized List<DemoStep> stepsFor(String runId) {
		if ((this.current != null) && this.current.runId().equals(runId)) {
			return List.of();
		}
		for (DemoRun run : this.history) {
			if (run.runId().equals(runId)) {
				return run.steps();
			}
		}
		return List.of();
	}

	public boolean knows(String runId) {
		return target(runId) != null;
	}

	// Streams one run's events to the sink: everything the run has already passed first,
	// the buffered stream's replay, then the live tail as it lands. Returns when the run
	// is terminal and every event has been sent, or for a history run once the replay
	// ends. The caller's sink may throw to end the stream early.
	public void stream(String runId, Consumer<String> sink) {
		Target target = target(runId);
		if (target == null) {
			return;
		}
		int index = 0;
		while ((index < target.events().size())
				&& (target.events().get(index).offsetMillis() <= elapsedMillis(target))) {
			sink.accept(target.events().get(index).json());
			index++;
			sleepQuiet(20);
		}
		if (!target.current()) {
			return;
		}
		while ((index < target.events().size()) && !Thread.currentThread().isInterrupted()) {
			if (target.events().get(index).offsetMillis() <= elapsedMillis(target)) {
				sink.accept(target.events().get(index).json());
				index++;
			}
			else {
				sleepQuiet(250);
			}
		}
		sleepQuiet(300);
	}

	public static List<String> actions() {
		return ACTIONS;
	}

	private synchronized Target target(String runId) {
		if ((this.current != null) && this.current.runId().equals(runId)) {
			return new Target(this.current.startedAt(), this.schedule, true);
		}
		for (DemoRun run : this.history) {
			if (run.runId().equals(runId)) {
				boolean failed = run.status() == RunStatus.FAILED;
				List<ScheduledEvent> events = buildSchedule(run.runId(), run.startedAt(), PLAN, run.steps(), failed);
				return new Target(run.startedAt(), events, false);
			}
		}
		return null;
	}

	private void loop() {
		while (!Thread.currentThread().isInterrupted()) {
			sleepQuiet(totalMillis());
			finishRun();
			sleepQuiet(3000);
			beginRun();
		}
	}

	private synchronized void beginRun() {
		String runId = "run-%03d".formatted(this.nextRun.incrementAndGet());
		Instant startedAt = Instant.now();
		this.current = new DemoRun(runId, GOAL, RunStatus.RUNNING, startedAt, null, List.of());
		this.schedule = buildSchedule(runId, startedAt, PLAN, SCRIPT, false);
	}

	private synchronized void finishRun() {
		if (this.current == null) {
			return;
		}
		this.history.addLast(
				new DemoRun(this.current.runId(), GOAL, RunStatus.COMPLETED, this.current.startedAt(), null, SCRIPT));
		while (this.history.size() > 20) {
			this.history.removeFirst();
		}
		this.current = null;
		this.schedule = List.of();
	}

	private void seedHistory() {
		Instant now = Instant.now();
		this.history.addLast(
				new DemoRun("run-039", GOAL, RunStatus.COMPLETED, now.minus(Duration.ofMinutes(12)), null, SCRIPT));
		this.history.addLast(new DemoRun("run-040", GOAL, RunStatus.FAILED, now.minus(Duration.ofMinutes(6)), null,
				List.of(new DemoStep("loadBrief", "completed", 2000),
						new DemoStep("researchContext", "completed", 4000),
						new DemoStep("draftOutline", "failed", 3000))));
		this.history
			.addLast(new DemoRun("run-041", GOAL, RunStatus.COMPLETED, now.minus(Duration.ofMinutes(2)), null, SCRIPT));
	}

	private long totalMillis() {
		long total = 200;
		for (DemoStep step : SCRIPT) {
			total += STEP_GAP_MILLIS + step.durationMs();
		}
		return total + 300 + 500;
	}

	private static long elapsedMillis(Target target) {
		return Duration.between(target.startedAt(), Instant.now()).toMillis();
	}

	private static List<ScheduledEvent> buildSchedule(String runId, Instant startedAt, List<DemoStep> plan,
			List<DemoStep> steps, boolean failed) {
		List<ScheduledEvent> events = new ArrayList<>();
		events.add(new ScheduledEvent(0,
				event("AgentProcessCreationEvent", startedAt, "\"processId\":\"" + runId + "\"")));
		long cursor = 200;
		events.add(new ScheduledEvent(cursor,
				event("AgentProcessPlanFormulatedEvent", startedAt.plusMillis(cursor), planOf(plan))));
		for (DemoStep step : steps) {
			cursor += STEP_GAP_MILLIS;
			events.add(new ScheduledEvent(cursor,
					event("ActionExecutionStartEvent", startedAt.plusMillis(cursor), actionOf(step.name()))));
			for (long tick = cursor + PROGRESS_TICK_MILLIS; tick < cursor
					+ step.durationMs(); tick += PROGRESS_TICK_MILLIS) {
				events.add(new ScheduledEvent(tick,
						event("ActionExecutionProgressEvent", startedAt.plusMillis(tick), actionOf(step.name()))));
			}
			long resultAt = cursor + step.durationMs();
			String status = (failed && "draftOutline".equals(step.name())) ? "FAILED" : "SUCCEEDED";
			events.add(new ScheduledEvent(resultAt, event("ActionExecutionResultEvent", startedAt.plusMillis(resultAt),
					actionOf(step.name()) + ",\"actionStatus\":{\"status\":\"" + status + "\"}")));
			cursor = resultAt;
			if (failed && "draftOutline".equals(step.name())) {
				break;
			}
		}
		cursor += 300;
		String terminal = failed ? "AgentProcessFailedEvent" : "AgentProcessCompletedEvent";
		events.add(new ScheduledEvent(cursor, event(terminal, startedAt.plusMillis(cursor), "")));
		return List.copyOf(events);
	}

	private static String event(String type, Instant at, String payload) {
		String tail = payload.isEmpty() ? "" : "," + payload;
		return "{\"type\":\"%s\",\"timestamp\":\"%s\"%s}".formatted(type, at.toString(), tail);
	}

	private static String planOf(List<DemoStep> plan) {
		StringBuilder actions = new StringBuilder("[");
		for (int i = 0; i < plan.size(); i++) {
			actions.append((i > 0) ? "," : "").append("{\"name\":\"").append(plan.get(i).name()).append("\"}");
		}
		return "\"plan\":{\"actions\":" + actions.append("]}").toString();
	}

	private static String actionOf(String name) {
		return "\"action\":{\"name\":\"" + name + "\"}";
	}

	private static void sleepQuiet(long millis) {
		try {
			Thread.sleep(millis);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

	public record DemoStep(String name, String status, long durationMs) {
	}

	public record DemoRun(String runId, String goal, RunStatus status, Instant startedAt, String refusalReason,
			List<DemoStep> steps) {
	}

	record ScheduledEvent(long offsetMillis, String json) {
	}

	private record Target(Instant startedAt, List<ScheduledEvent> events, boolean current) {
	}

}
