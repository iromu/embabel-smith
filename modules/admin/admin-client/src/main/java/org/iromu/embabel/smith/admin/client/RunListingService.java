/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import org.iromu.embabel.smith.trace.TraceRecord;
import org.iromu.embabel.smith.trace.TraceRecord.StepRecord;
import org.iromu.embabel.smith.trace.TraceStore;

/**
 * The listing an observer pulls: the ledger's live entries plus the refused runs the
 * trace store carries, most recent first.
 *
 * @author Ivan Rodriguez
 */
public class RunListingService {

	private final RunLedger ledger;

	// Null when the host has no trace store of its own: the listing then carries the
	// ledger alone.
	private final TraceStore traceStore;

	public RunListingService(RunLedger ledger, TraceStore traceStore) {
		this.ledger = ledger;
		this.traceStore = traceStore;
		this.seedFinishedHistory();
	}

	/**
	 * The in-flight and recent runs, most recent first.
	 * @return the merged listing
	 */
	public List<RunEntry> listing() {
		List<TraceRecord> records = this.traceRecords();
		this.closeAbortedRuns(records);
		List<RunEntry> entries = new ArrayList<>(this.ledger.entries());
		entries.addAll(this.refusedRuns(records));
		entries.sort(Comparator.comparing(RunEntry::startedAt).reversed());
		return List.copyOf(entries);
	}

	/**
	 * The steps one recorded run carries in the trace store, in execution order — empty
	 * when the run never reached a record, or the host has no trace store.
	 * @param runId the run's id
	 * @return the recorded steps
	 */
	public List<StepRecord> stepsFor(String runId) {
		if (this.traceStore == null) {
			return List.of();
		}
		return this.traceRecords()
			.stream()
			.filter((record) -> Objects.equals(runId, record.runId()))
			.findFirst()
			.map(TraceRecord::steps)
			.orElse(List.of());
	}

	// The trace store exposes no incremental read, and the listing is polled at the push
	// cadence, so the whole file is read each time.
	private List<TraceRecord> traceRecords() {
		if (this.traceStore == null) {
			return List.of();
		}
		return this.traceStore.read().records();
	}

	// A run whose action threw never reaches a terminal state the platform reports, so
	// its in-flight entry stays open until the trace store's abort proof closes it.
	// Each proof closes one entry: records append in completion order, entries in
	// creation order, so the match runs oldest-in-flight first.
	private void closeAbortedRuns(List<TraceRecord> records) {
		for (TraceRecord record : records) {
			if (record.success() || !isRunAborted(record.error())) {
				continue;
			}
			for (RunEntry entry : this.ledger.entries()) {
				if (closes(entry, record)) {
					this.ledger.markFailed(entry.runId());
					break;
				}
			}
		}
	}

	private static boolean closes(RunEntry entry, TraceRecord record) {
		return (entry.status() == RunStatus.RUNNING) && Objects.equals(entry.goal(), record.goal())
				&& !record.timestamp().isBefore(entry.startedAt());
	}

	// RuntimeCore's own abort line: the one failure shape that proves the run reached
	// the platform and died there, rather than never leaving it.
	private static boolean isRunAborted(String error) {
		return (error != null) && error.startsWith("Goal '") && error.contains("' run aborted: ");
	}

	private List<RunEntry> refusedRuns(List<TraceRecord> records) {
		if (this.traceStore == null) {
			return List.of();
		}
		List<RunEntry> refusals = new ArrayList<>();
		for (TraceRecord record : records) {
			// An aborted run became a process and the ledger carries it; a refusal
			// never did, so its record is the only place it exists.
			if (!record.success() && record.steps().isEmpty() && !isRunAborted(record.error())) {
				refusals.add(new RunEntry(record.runId(), record.goal(), RunStatus.REFUSED, record.timestamp(),
						record.error()));
			}
		}
		if (refusals.size() > RunLedger.RECENT_WINDOW) {
			refusals = refusals.subList(refusals.size() - RunLedger.RECENT_WINDOW, refusals.size());
		}
		return refusals;
	}

	// A record whose steps ran is a run that became a process in an earlier boot: its
	// history seeds the new boot's ledger, keyed by the record's own id.
	private void seedFinishedHistory() {
		if (this.traceStore == null) {
			return;
		}
		for (TraceRecord record : this.traceStore.read().records()) {
			if (!record.steps().isEmpty()) {
				this.ledger.seedFinished(record.runId(), record.goal(),
						record.success() ? RunStatus.COMPLETED : RunStatus.FAILED, record.timestamp());
			}
		}
	}

}
