/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.client;

import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.embabel.agent.api.event.AbstractAgentProcessEvent;
import com.embabel.agent.api.event.AgentProcessCompletedEvent;
import com.embabel.agent.api.event.AgentProcessCreationEvent;
import com.embabel.agent.api.event.AgentProcessEvent;
import com.embabel.agent.api.event.AgentProcessFailedEvent;
import com.embabel.agent.api.event.AgentProcessTerminatedEvent;
import com.embabel.agent.api.event.AgenticEventListener;
import com.embabel.agent.core.AgentProcess;

/**
 * The in-memory ledger of this boot's runs: every process the platform reports through
 * the event SPI, from creation to its terminal state.
 *
 * @author Ivan Rodriguez
 */
public class RunLedger implements AgenticEventListener {

	/** How many finished runs the ledger keeps beside the in-flight ones. */
	public static final int RECENT_WINDOW = 100;

	private final Map<String, RunEntry> entries = new LinkedHashMap<>();

	private final int window;

	public RunLedger() {
		this(RECENT_WINDOW);
	}

	public RunLedger(int window) {
		this.window = window;
	}

	@Override
	public synchronized void onProcessEvent(AgentProcessEvent event) {
		if (event instanceof AbstractAgentProcessEvent processEvent) {
			backfillGoal(processEvent.getAgentProcess());
		}
		if (event instanceof AgentProcessCreationEvent creation) {
			record(creation);
		}
		else if (event instanceof AgentProcessCompletedEvent completed) {
			finish(completed.getProcessId(), RunStatus.COMPLETED);
		}
		else if (event instanceof AgentProcessFailedEvent failed) {
			finish(failed.getProcessId(), RunStatus.FAILED);
		}
		else if (event instanceof AgentProcessTerminatedEvent terminated) {
			finish(terminated.getProcessId(), RunStatus.TERMINATED);
		}
	}

	/**
	 * The listed entries, in the order the runs were seen.
	 * @return an immutable snapshot of the ledger
	 */
	public synchronized List<RunEntry> entries() {
		return List.copyOf(this.entries.values());
	}

	/**
	 * Seeds one finished run read back from the trace store, so a boot's history survives
	 * a restart.
	 * @param runId the trace record's own id
	 * @param goal the goal the run recorded
	 * @param status the terminal status the record carries
	 * @param startedAt the time the record was written
	 */
	public synchronized void seedFinished(String runId, String goal, RunStatus status, Instant startedAt) {
		this.entries.put(runId, new RunEntry(runId, goal, status, startedAt, null));
		this.evict();
	}

	// An action's exception leaves the process without a terminal event the platform
	// would report, so the listing closes the entry from the trace store's proof.
	public synchronized void markFailed(String runId) {
		finish(runId, RunStatus.FAILED);
	}

	private void record(AgentProcessCreationEvent event) {
		AgentProcess process = event.getAgentProcess();
		var goal = process.getGoal();
		String goalName = (goal != null) ? goal.getName() : null;
		this.entries.put(event.getProcessId(),
				new RunEntry(event.getProcessId(), goalName, RunStatus.RUNNING, event.getTimestamp(), null));
		this.evict();
	}

	// A process carries its goal only once the plan is formulated, so the creation
	// event's own goal is null and the name arrives with a later event.
	private void backfillGoal(AgentProcess process) {
		RunEntry entry = this.entries.get(process.getId());
		if ((entry != null) && (entry.goal() == null) && (process.getGoal() != null)) {
			this.entries.put(process.getId(), entry.withGoal(process.getGoal().getName()));
		}
	}

	private void finish(String processId, RunStatus status) {
		RunEntry existing = this.entries.get(processId);
		if (existing != null) {
			this.entries.put(processId, existing.withStatus(status));
			this.evict();
		}
	}

	// The oldest finished entries leave first; an in-flight entry is live state and never
	// evicted.
	private void evict() {
		Iterator<Map.Entry<String, RunEntry>> it = this.entries.entrySet().iterator();
		while (this.entries.size() > this.window && it.hasNext()) {
			Map.Entry<String, RunEntry> entry = it.next();
			if (entry.getValue().status() != RunStatus.RUNNING) {
				it.remove();
			}
		}
	}

}
