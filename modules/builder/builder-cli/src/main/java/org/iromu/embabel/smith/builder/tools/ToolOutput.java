/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.tools;

public final class ToolOutput {

	/**
	 * The most characters any builder tool returns. Chosen to be far below the 200,000-
	 * character corpus the loader will happily hand over, and large enough that a
	 * document listing or a scan report is never the thing that got cut.
	 */
	public static final int MAX_CHARS = 20_000;

	private ToolOutput() {
	}

	/**
	 * The text a tool returns: {@code body}, cut at {@link #MAX_CHARS} with a marker
	 * naming what was left out.
	 * @param body the rendered result, possibly longer than the cap
	 * @return the capped result
	 */
	public static String cap(String body) {
		if (body.length() <= MAX_CHARS) {
			return body;
		}
		return body.substring(0, MAX_CHARS) + System.lineSeparator() + "[truncated at " + MAX_CHARS + " characters; "
				+ (body.length() - MAX_CHARS) + " characters were not included]";
	}

}
