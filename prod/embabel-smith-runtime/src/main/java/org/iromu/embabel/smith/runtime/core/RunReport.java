/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.List;

// Carried rather than logged: the studio embeds this core, the CLI drives it, and neither reads the other's log.
public record RunReport(List<String> lines) {

	public RunReport {
		lines = List.copyOf(lines);
	}

	/**
	 * The report with nothing to say — an ingest of packs that carry no skills.
	 * @return the empty report
	 */
	public static RunReport none() {
		return new RunReport(List.of());
	}

	/**
	 * Whether there is anything worth printing.
	 * @return true when the ingest noticed something
	 */
	public boolean isEmpty() {
		return this.lines.isEmpty();
	}

	/**
	 * The lines as text, one per line, for a caller that prints rather than lists.
	 * @return the report as text, empty when there is nothing to say
	 */
	public String describe() {
		return this.lines.isEmpty() ? "" : String.join("\n", this.lines) + "\n";
	}

}
