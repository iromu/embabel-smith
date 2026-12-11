/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.baseline;

import java.util.ArrayList;
import java.util.List;

import org.iromu.embabel.smith.builder.core.SpecPromptCaller;
import org.iromu.embabel.smith.selfimprove.innerloop.ModelCallMeter;
import org.iromu.embabel.smith.selfimprove.referee.FrozenTaskSet;

/**
 * Asks the frozen prompts of a live model and scores what comes back.
 *
 * @author Ivan Rodriguez
 */
public final class BaselineRun {

	private final FrozenTaskSet tasks;

	private final SpecPromptCaller answers;

	private final ModelCallMeter meter;

	/**
	 * Create a measurement run.
	 * @param tasks the frozen set to ask
	 * @param answers the answer seam; the live run passes
	 * {@link org.iromu.embabel.smith.builder.core.AiSpecPromptCaller}, an offline test
	 * passes a canned table
	 * @param meter the counter every paid call has to pass through
	 */
	public BaselineRun(FrozenTaskSet tasks, SpecPromptCaller answers, ModelCallMeter meter) {
		this.tasks = tasks;
		this.answers = answers;
		this.meter = meter;
	}

	/**
	 * One pass: ask every frozen prompt once, with nothing in front of it, and score the
	 * answers on both arms.
	 * @return both arms of the score for this pass
	 */
	public ScoredAnswers measure() {
		return ScoredAnswers.of(this.tasks, askOnce());
	}

	/**
	 * Several passes over the same unchanged process, for the repeat-to-repeat floor.
	 * @param repeats how many passes to make
	 * @return one scoring per pass, in pass order
	 */
	public List<ScoredAnswers> repeats(int repeats) {
		List<ScoredAnswers> passes = new ArrayList<>();
		for (int pass = 0; pass < repeats; pass++) {
			passes.add(measure());
		}
		return List.copyOf(passes);
	}

	/**
	 * The calls spent so far, read off the meter.
	 * @return the model calls this run has made
	 */
	public int modelCalls() {
		return this.meter.count();
	}

	private List<String> askOnce() {
		List<String> answers = new ArrayList<>();
		for (var task : this.tasks.tasks()) {
			answers.add(this.meter.counted(() -> this.answers.call(null, task.prompt())));
		}
		return List.copyOf(answers);
	}

}
