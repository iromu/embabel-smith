/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.embabel.agent.api.event.AgentProcessEvent;
import com.embabel.agent.api.event.AgenticEventListener;
import com.embabel.agent.api.event.LlmRetryEvent;
import com.embabel.agent.api.event.ReplanRequestedEvent;

// The platform raises both events, not a pack — without this listener a re-plan reads like a run that never asked.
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

	// One listener per boot serves every process, so a host running twice must clear
	// between runs.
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
