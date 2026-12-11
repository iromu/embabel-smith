/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.control;

import java.util.List;

import org.iromu.embabel.smith.builder.improve.ApprovalQueue;
import org.iromu.embabel.smith.builder.improve.ApprovalQueue.LoopPublisher;
import org.iromu.embabel.smith.builder.improve.LifecycleTransitions;
import org.iromu.embabel.smith.builder.improve.PendingCandidate;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleState;
import org.iromu.embabel.smith.builder.security.AgentSpecSecurityScanner;
import org.iromu.embabel.smith.common.model.AgentSpec;
import org.iromu.embabel.smith.selfimprove.referee.Candidate;
import org.iromu.embabel.smith.selfimprove.referee.RefereeReport;

/**
 * Human control for the loop: a candidate that cleared the gate is held in the product's
 * own approval queue and nothing is published.
 *
 * @author Ivan Rodriguez
 */
public final class HeldForApproval {

	/**
	 * The publisher this POC hands a queue. It refuses rather than writing, and names the
	 * fixed artifact it is honouring. It is needed at all because
	 * {@code ApprovalQueue.enqueue} takes a publisher even on the hold path, where it is
	 * never called; handing it one that could write would make "publish nothing" depend
	 * on the flag staying false.
	 */
	private static final LoopPublisher NOTHING_PUBLISHED = (candidate) -> {
		throw new IllegalStateException("candidate '" + candidate.id() + "' was not published: POC 27 holds gated"
				+ " candidates for a human decision and publishes none. evidence/MUTABILITY.md fixes human-control"
				+ " (approval queue holds, auto-publish off, commit-never-push) as an artifact a generation may not"
				+ " turn, so the loop has no code path that writes a pack to a source. The candidate stays held.");
	};

	private final ApprovalQueue queue = new ApprovalQueue();

	private final AgentSpecSecurityScanner scanner = new AgentSpecSecurityScanner();

	/**
	 * Holds one candidate that cleared the gate.
	 * @param candidate the variant the referee scored
	 * @param report the referee's verdict on it; it must record a pass
	 * @param baseline the pass-rate the candidate had to beat, recorded on the held
	 * record so the human sees what it beat rather than having to trust the loop
	 * @throws IllegalStateException if the report did not gate the candidate, or gated it
	 * without a score: an ungated candidate in the queue is one a human would approve
	 * without the gate having passed, and a pass with no score is a report built wrong
	 */
	public void hold(Candidate candidate, RefereeReport report, double baseline) {
		if (!report.gated()) {
			throw new IllegalStateException("candidate '" + candidate.name() + "' is not held: the referee did not"
					+ " gate it (rejected at " + report.gateStage() + ", reasons " + report.gateReasons() + "). Only a"
					+ " candidate that cleared every gate may enter the approval queue.");
		}
		Double gateScore = report.gateScore();
		if (gateScore == null) {
			throw new IllegalStateException("candidate '" + candidate.name() + "' is reported gated but carries no"
					+ " re-eval score, so the held record could not state what it achieved.");
		}
		AgentSpec pack = candidate.spec();
		LifecycleMetadata proposed = LifecycleTransitions.sidecarFor(pack, gateScore,
				LifecycleTransitions.onPublished(LifecycleState.INCUBATING));
		this.queue.enqueue(new PendingCandidate(candidate.name(), pack.name(), pack, proposed, gateScore, baseline,
				this.scanner.scan(pack), List.of(), diff(report)), false, NOTHING_PUBLISHED);
	}

	/**
	 * How many candidates are held awaiting a decision. This is the number the POC
	 * reports as its approval-queue yield; it is a reported number, not a target.
	 * @return the held count.
	 */
	public int held() {
		return this.queue.size();
	}

	/**
	 * The held candidates, in the order they were held.
	 * @return their identifiers, so a run record can name what is waiting rather than
	 * only how much.
	 */
	public List<String> heldIds() {
		return this.queue.pending().stream().map(PendingCandidate::id).toList();
	}

	private static String diff(RefereeReport report) {
		return "gate re-eval " + String.format("%.3f", report.gateScore()) + ", frozen check "
				+ String.format("%.3f", report.frozenScore()) + " over " + report.scoredTaskIds().size()
				+ " frozen tasks; excluded " + report.excludedProposedTaskIds().size() + " proposed task(s)";
	}

}
