/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder;

import java.util.function.Supplier;

/**
 * The build's progress as it happens: which pipeline stage is running and for how long,
 * and the observable detail of what the build is doing — the draft's shape, an eval
 * round, the action or tool a running spec executes, the verdicts. The studio's build
 * stream renders these as frames beside the model's tokens; a caller that wants nothing
 * installs {@link #NOOP}, and the build runs exactly as it did before.
 */
public interface BuildObserver {

	BuildObserver NOOP = new BuildObserver() {
		@Override
		public void stage(String stage, StageState state, long elapsedMillis) {
		}

		@Override
		public void event(String kind, String message) {
		}
	};

	/**
	 * A pipeline stage moved. {@code elapsedMillis} counts the stage's own runtime; it is
	 * zero while the stage is only started.
	 * @param stage the stage's name, e.g. {@code compile} or {@code evaluate}
	 * @param state whether the stage started, finished, or failed
	 * @param elapsedMillis the stage's runtime in milliseconds when it is not started
	 */
	void stage(String stage, StageState state, long elapsedMillis);

	/**
	 * One observable detail of the build. The kind names the concern — {@code draft},
	 * {@code
	* eval}, {@code run}, {@code score}, {@code security}, {@code publish},
	 * {@code blocked} — and the message reads it.
	 * @param kind the concern the detail belongs to
	 * @param message the detail, as one readable line
	 */
	void event(String kind, String message);

	/**
	 * Runs a stage's work between its started and done frames, marking the stage failed
	 * when the work throws — the frame the build dies inside is the frame the stream must
	 * carry.
	 * @param stage the stage's name
	 * @param observer the build's observer
	 * @param work the stage's work
	 * @param <T> the stage's result type
	 * @return the work's result
	 */
	static <T> T observed(String stage, BuildObserver observer, Supplier<T> work) {
		observer.stage(stage, StageState.STARTED, 0L);
		long start = System.nanoTime();
		try {
			T result = work.get();
			observer.stage(stage, StageState.DONE, elapsedMillis(start));
			return result;
		}
		catch (RuntimeException | Error ex) {
			observer.stage(stage, StageState.FAILED, elapsedMillis(start));
			throw ex;
		}
	}

	/** Milliseconds since a {@code System.nanoTime()} mark. */
	static long elapsedMillis(long startNanos) {
		return (System.nanoTime() - startNanos) / 1_000_000L;
	}

	/** A stage's motion through the pipeline. */
	enum StageState {

		STARTED, DONE, FAILED

	}

}
