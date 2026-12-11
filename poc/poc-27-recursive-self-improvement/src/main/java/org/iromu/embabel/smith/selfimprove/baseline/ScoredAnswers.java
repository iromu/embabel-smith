/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.baseline;

import java.util.List;

import org.iromu.embabel.smith.builder.eval.EvalScorer;
import org.iromu.embabel.smith.selfimprove.referee.FrozenTaskSet;

/**
 * One answer set scored twice, because the frozen set asks more of an answer than the
 * gate's scorer can carry.
 *
 * @author Ivan Rodriguez
 */
public record ScoredAnswers(double gateScore, List<String> gateFailingTaskIds, double fullConditionScore,
		List<String> fullConditionFailingTaskIds) {

	public ScoredAnswers {
		gateFailingTaskIds = List.copyOf(gateFailingTaskIds);
		fullConditionFailingTaskIds = List.copyOf(fullConditionFailingTaskIds);
	}

	/**
	 * Scores one answer set on both arms.
	 * @param tasks the frozen set the answers answer
	 * @param answers one answer per task, in task order; a missing answer scores as a
	 * failure on both arms, never as a pass
	 * @return both numbers, with the tasks each arm rejected
	 */
	public static ScoredAnswers of(FrozenTaskSet tasks, List<String> answers) {
		var gateTasks = tasks.toEvalTasks();
		return new ScoredAnswers(EvalScorer.score(gateTasks, answers), EvalScorer.failingTasks(gateTasks, answers),
				tasks.score(answers), tasks.failedTaskIds(answers));
	}

	/**
	 * Whether the arm the gate scores with has anywhere left to go. The full-condition
	 * arm is deliberately not consulted: an improvement the gate cannot see cannot clear
	 * the gate, so headroom that only the second arm can measure is not headroom the
	 * outer loop can use.
	 * @return {@code true} when at least one frozen task fails the gate's arm
	 */
	public boolean gateArmHasHeadroom() {
		return !this.gateFailingTaskIds.isEmpty();
	}

}
