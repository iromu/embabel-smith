/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.outerloop;

/**
 * A pass the launcher stopped rather than took, carrying the reason it stopped for.
 *
 * @author Ivan Rodriguez
 */
public final class OuterLoopRefused extends RuntimeException {

	/**
	 * A pass that was stopped rather than taken.
	 * @param reason what the launcher observed, in the words it prints
	 */
	public OuterLoopRefused(String reason) {
		super(reason);
	}

}
