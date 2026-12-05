/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime.core;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.embabel.agent.api.event.AgentProcessEvent;
import com.embabel.agent.api.event.AgenticEventListener;
import com.embabel.agent.api.event.LlmRetryEvent;
import com.embabel.agent.api.event.ReplanRequestedEvent;

/**
 * The platform events a run's reader needs and the run itself never prints, kept as lines
 * for whoever reports the run.
 *
 * <p>
 * <b>Why a listener rather than a step.</b> Both events this keeps are raised by the
 * platform, not by a pack: a re-plan request comes from a tool an action called
 * ({@code ReplanningTool} / {@code ConditionalReplanningTool}) and a retry comes from the
 * LLM-operations layer's own attempt counter. Neither has a line in the run report
 * otherwise, so a run that asked for a new plan reads exactly like a run that did not,
 * and a step that spent minutes retrying reads as a slow model. The channel is the one
 * the platform already uses for its own tool statistics:
 * {@code AgentPlatformConfiguration.eventListener(List<AgenticEventListener>)} composes
 * every {@code AgenticEventListener} bean in the context and
 * {@code ProcessContext.onProcessEvent} fans each process event out to that composite, so
 * a bean of this type is reached by every process the booted platform runs. The builder's
 * own {@code DeployedBuilderPackCallsValidatePackTest} observes tool calls the same way
 * and is the precedent that host beans really are composed rather than ignored.
 *
 * <p>
 * <b>The two bars on a step running again, and which is which.</b> A re-plan request does
 * not re-open the step that made it: {@code SimpleAgentProcess.handleReplanRequest} adds
 * the requesting action's name to a blacklist and the next plan is built against a
 * planning system that filters that name out. That bar lasts one planning cycle — the
 * same method clears the blacklist as soon as a plan is found. The standing bar is the
 * step's own {@code canRerun} field, which decides whether the step may execute a second
 * time at all. So a step reappearing in a run needs both: the re-plan to have moved past
 * the blacklist and {@code canRerun} to permit a repeat. The line below says the first
 * and points at the second rather than settling it, because this class cannot read a
 * step's field from an event.
 *
 * <p>
 * <b>Why a list rather than a log.</b> The same reason {@link ScriptCallLog} gives: the
 * core is embedded by the studio and driven by the CLI, and a fact that only reaches a
 * logger is invisible to whichever of the two did not configure the appender. The list is
 * thread-safe because a retry is published from whichever thread the attempt counter is
 * on, not the one that started the run.
 *
 * <p>
 * <b>What it does not claim.</b> A re-plan line says a request was made, not that a new
 * plan came of it. Nothing here is persisted: {@code TraceRecordJson} is one strict
 * record per run and rejects an extra field, so these stay printed lines.
 *
 * @author Ivan Rodriguez
 */
public class RePlanEvents implements AgenticEventListener {

	private final List<String> lines = new CopyOnWriteArrayList<>();

	@Override
	public void onProcessEvent(AgentProcessEvent event) {
		if (event instanceof ReplanRequestedEvent replan) {
			this.lines.add(replanLine(replan));
		}
		else if (event instanceof LlmRetryEvent retry) {
			this.lines.add(retryLine(retry));
		}
	}

	/**
	 * The recorded lines, in the order the events arrived.
	 * @return one line per event, empty when the run raised neither
	 */
	public List<String> lines() {
		return List.copyOf(this.lines);
	}

	/**
	 * Whether the run raised nothing this listener keeps.
	 * @return true when no line was recorded
	 */
	public boolean isEmpty() {
		return this.lines.isEmpty();
	}

	/**
	 * The lines as text, one per line, for a caller that prints rather than lists.
	 * @return the lines joined, empty when there were none
	 */
	public String describe() {
		return this.lines.isEmpty() ? "" : String.join("\n", this.lines) + "\n";
	}

	/**
	 * Forget what was recorded. The booted platform composes one listener per boot and
	 * every process reaches it, so on a host that runs more than once against one context
	 * — a test, or an embedded caller — the lines have to be cleared to mean the run they
	 * are printed beside.
	 */
	public void reset() {
		this.lines.clear();
	}

	private static String replanLine(ReplanRequestedEvent replan) {
		return "re-plan requested: " + reasonOf(replan)
				+ " — the step that asked is blacklisted from the plan built next, and a step"
				+ " reappears only once that cycle passes and its own canRerun permits a repeat";
	}

	private static String retryLine(LlmRetryEvent retry) {
		return "llm retry: attempt " + retry.getAttempts() + " of " + retry.getMaxAttempts() + " failed — "
				+ describe(retry.getThrowable()) + "; the step is still running, this is the platform retrying";
	}

	private static String reasonOf(ReplanRequestedEvent replan) {
		String reason = replan.getReason();
		return (reason == null || reason.isBlank()) ? "no reason given" : reason;
	}

	private static String describe(Throwable throwable) {
		if (throwable == null) {
			return "no reason given";
		}
		String message = throwable.getMessage();
		return (message == null || message.isBlank()) ? throwable.getClass().getSimpleName() : message;
	}

}
