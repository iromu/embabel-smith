/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.tools;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.iromu.embabel.smith.common.trace.TraceStore;

import org.springframework.stereotype.Component;

/**
 * What the driver has opened for the model to read. This is the whole of a builder tool's
 * reach into the build: a tool has no path of its own, no source of its own and no store
 * of its own — it reads what the driver put here. The fields are set after the context
 * boots because a {@code @Bean} method cannot take the build's inputs, and one build runs
 * per process, so there is no concurrency to design for. Rationale:
 * docs/architecture/builder.md.
 *
 * @author Ivan Rodriguez
 */
@Component
public class ToolSurface {

	private static final int MEMO_ENTRIES = 128;

	private final Map<String, String> memo = new LinkedHashMap<>();

	private List<Path> blueprintRoots = List.of();

	private Path libraryRoot;

	private TraceStore traceStore;

	/**
	 * Opens the document roots a step may list and read. The model cannot add to this
	 * list; it can only ask about documents inside it.
	 * @param roots the directories the driver was given as its documents, in the order it
	 * was given them
	 */
	public void openedTo(List<Path> roots) {
		this.blueprintRoots = List.copyOf(roots);
	}

	/**
	 * The directories a document tool may read.
	 * @return the roots the driver opened, empty when it opened none
	 */
	public List<Path> blueprintRoots() {
		return this.blueprintRoots;
	}

	/**
	 * Opens the pack library a step may list and rank.
	 * @param root the directory the driver treats as the library, or {@code null} for
	 * none
	 */
	public void openedLibrary(Path root) {
		this.libraryRoot = root;
	}

	/**
	 * The library a pack-listing tool may read.
	 * @return the library directory, or {@code null} when the driver opened none
	 */
	public Path libraryRoot() {
		return this.libraryRoot;
	}

	/**
	 * Opens the trace store a step may read. The builder deliberately has no trace-store
	 * implementation of its own — the file store lives in
	 * {@code embabel-smith-runtime-common}, which this module does not depend on.
	 * @param store the store the driver supplied, or {@code null} for none
	 */
	public void openedTraces(TraceStore store) {
		this.traceStore = store;
	}

	/**
	 * The store a trace tool may read.
	 * @return the driver's trace store, or {@code null} when none is wired
	 */
	public TraceStore traceStore() {
		return this.traceStore;
	}

	/**
	 * Begins a run: forgets every answer of the previous one, so a repeat is deduped
	 * within a build and never across two.
	 */
	public void startRun() {
		this.memo.clear();
	}

	/**
	 * The answer to a call that has already been made in this run, or the first answer.
	 * @param tool the tool's name
	 * @param arguments the arguments exactly as the model sent them
	 * @param firstAnswer the body that computes the answer when this call is new
	 * @return the rendered result, prefixed to say so when it is a repeat
	 */
	public String remembered(String tool, String arguments, Supplier<String> firstAnswer) {
		String key = tool + " " + ((arguments != null) ? arguments.trim() : "");
		String seen = this.memo.get(key);
		if (seen != null) {
			return "[identical to an earlier call in this run, answered from it rather than re-run]"
					+ System.lineSeparator() + seen;
		}
		String answer = firstAnswer.get();
		remember(key, answer);
		return answer;
	}

	private void remember(String key, String answer) {
		if (this.memo.size() >= MEMO_ENTRIES) {
			String oldest = this.memo.keySet().iterator().next();
			this.memo.remove(oldest);
		}
		this.memo.put(key, answer);
	}

}
