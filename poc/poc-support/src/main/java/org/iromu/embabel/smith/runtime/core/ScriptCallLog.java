/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

// A list rather than a logger: the studio embeds this core and the CLI drives it; a logger reaches only one of them.
public final class ScriptCallLog {

	private final List<Call> calls = new CopyOnWriteArrayList<>();

	private final List<String> notes = new CopyOnWriteArrayList<>();

	public void record(String skill, String callable, String engine, String status, long elapsedMs) {
		this.calls.add(new Call(skill, callable, engine, status, elapsedMs));
	}

	/**
	 * Say that an output ceiling was asked for and could not be honoured.
	 * @param printed how many characters were handed over anyway
	 */
	public void outputUncapped(int printed) {
		String line = "script output: " + printed + " characters printed and all of them handed over"
				+ " — the ceiling was not applied, because this platform version offers no way to"
				+ " rewrite a printed result";
		if (!this.notes.contains(line)) {
			this.notes.add(line);
		}
	}

	/**
	 * The calls as lines, in the order they were made, after any note about them.
	 * @return one line per call, in the order they were made, notes first
	 */
	public List<String> lines() {
		return java.util.stream.Stream.concat(this.notes.stream(), this.calls.stream().map(Call::line)).toList();
	}

	/**
	 * Whether the run made no script call and left no note about one.
	 * @return true when nothing was recorded and no note about a call was left
	 */
	public boolean isEmpty() {
		return this.calls.isEmpty() && this.notes.isEmpty();
	}

	/**
	 * The calls as text, one per line, for a caller that prints rather than lists.
	 * @return the lines joined, empty when there were none
	 */
	public String describe() {
		return this.calls.isEmpty() ? "" : String.join("\n", lines()) + "\n";
	}

	public record Call(String skill, String callable, String engine, String status, long elapsedMs) {

		/**
		 * The call as one line of the run's output.
		 * @return the line
		 */
		public String line() {
			return "script call: skill '" + this.skill + "' " + this.callable + " via " + this.engine + ": "
					+ this.status + " in " + this.elapsedMs + "ms";
		}

	}

}
