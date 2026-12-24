/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server.signals;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.iromu.embabel.smith.admin.client.RunEntry;
import org.iromu.embabel.smith.admin.server.discovery.RunBoard;
import org.iromu.embabel.smith.admin.server.discovery.RunBoardCache;
import org.iromu.embabel.smith.admin.server.observe.FailureSignalClassifier;

import org.springframework.stereotype.Service;

/**
 * The fleet's recent failure signals: every listed run the classifier reads as a signal —
 * a failed run or a refusal of any kind — over the merged boards, newest first.
 *
 * @author Ivan Rodriguez
 */
@Service
public class FleetSignalService {

	// The listing keeps a bounded window per runtime; the surface shows the fleet's most
	// recent signals rather than the whole window.
	private static final int CAP = 50;

	private final RunBoardCache boards;

	public FleetSignalService(RunBoardCache boards) {
		this.boards = boards;
	}

	public List<SignalView> signals() {
		List<SignalView> signals = new ArrayList<>();
		for (RunBoard board : this.boards.fleetBoards()) {
			for (RunEntry run : board.runs()) {
				FailureSignalClassifier.fromRunEntry(run)
					.ifPresent((signal) -> signals.add(new SignalView(board.runtime(), run.runId(), run.goal(),
							signal.kind(), signal.detail(), signal.tier(), run.startedAt())));
			}
		}
		signals.sort(Comparator.comparing(SignalView::at, Comparator.nullsLast(Comparator.reverseOrder())));
		return ((signals.size() > CAP) ? List.copyOf(signals.subList(0, CAP)) : List.copyOf(signals));
	}

}
