/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.innerloop;

/**
 * The counter every paid call in this package has to pass through.
 *
 * @author Ivan Rodriguez
 */
public final class ModelCallMeter {

	private int calls;

	/**
	 * Run something that spends a model call.
	 * @param call the work
	 * @param <T> what it returns
	 * @return what the work produced.
	 */
	public <T> T counted(Call<T> call) {
		this.calls++;
		return call.apply();
	}

	/**
	 * The calls spent so far.
	 * @return the count, which the inner loop's runs leave at zero.
	 */
	public int count() {
		return this.calls;
	}

	/**
	 * A unit of work that would cost a model call.
	 *
	 * @param <T> what it returns
	 * @author Ivan Rodriguez
	 */
	@FunctionalInterface
	public interface Call<T> {

		/**
		 * Do the work.
		 * @return whatever the work produced.
		 */
		T apply();

	}

}
