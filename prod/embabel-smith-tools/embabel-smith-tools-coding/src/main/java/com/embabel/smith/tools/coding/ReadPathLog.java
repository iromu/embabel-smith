/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.tools.coding;

import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * What the published file tools read, kept so a run can say what it touched rather than
 * only what it changed.
 *
 * <p>
 * Upstream's {@code FileReadLog.getPathsRead()} is the narrower of its two logs and the
 * one with the gap: it belongs to the read-only instance, so it misses the searches this
 * addon publishes from {@code LocalDirectory}, and it records a path and nothing else. A
 * run that says "it read {@code notes.txt}" without saying which tool answered and under
 * which root has described an event it cannot check — so each record carries three
 * things: the file, the tool, the root.
 *
 * <p>
 * A call is recorded when the tool that answered is one that only looks; a write absorbed
 * here would stop the log meaning "what the run saw". A refused call records nothing,
 * because confinement refused means nothing was read and the refusal is already in the
 * tool result naming the path and root. The partition is asserted against the group's own
 * offered surface by this module's test, so a platform release adding a reader fails a
 * test rather than shrinking the record in silence.
 *
 * <p>
 * The list holds the most recent {@link #MAX_RECORDS} reads and says how many it dropped,
 * because the tools are beans and one instance answers every run in the process — the
 * same reason {@link RunRoot} is a boot-time value. A run takes {@link #reads()} at its
 * start and reports what was appended after that point; nothing here needs a run boundary
 * to be correct. That attribution is exact while nothing has been dropped.
 *
 * @author Ivan Rodriguez
 */
public final class ReadPathLog {

	/**
	 * The offered methods that only look. The searches are in this list because walking
	 * the root and naming what is in it is a read, whether or not a file's contents came
	 * back.
	 */
	public static final Set<String> READ_TOOLS = Set.of("readFile", "listFiles", "findFiles", "findPatternInProject",
			"fileSize", "fileCount");

	/**
	 * The offered methods that change something, stated so the test can assert that the
	 * two lists cover the surface rather than trusting that they do.
	 */
	public static final Set<String> WRITE_TOOLS = Set.of("createFile", "writeFile", TargetedEditTool.EDIT_FILE,
			"appendFile", "delete", "createDirectory");

	/**
	 * A memory bound on a bean that outlives every run. Oldest-first eviction, so what
	 * survives is the most recent and {@link #describe()} names the count it dropped
	 * rather than leaving the omission to be inferred.
	 */
	public static final int MAX_RECORDS = 1000;

	private final Deque<Read> reads = new LinkedBlockingDeque<>(MAX_RECORDS);

	private final AtomicInteger dropped = new AtomicInteger();

	/**
	 * Whether a named tool is one this log records.
	 * @param toolName the name as the group offers it
	 * @return true when calling it reads rather than writes
	 */
	public static boolean records(String toolName) {
		return READ_TOOLS.contains(toolName);
	}

	/**
	 * Note one answered read, evicting the oldest when the log is full.
	 * @param file the file or directory touched, resolved inside the root
	 * @param tool the tool that answered
	 * @param root the root it was confined to
	 */
	void record(String file, String tool, String root) {
		Read entry = new Read(file, tool, root);
		while (!this.reads.offerLast(entry)) {
			// Only an eviction that happened counts, so the dropped total is the number
			// of records this log
			// held and no longer shows.
			if (this.reads.pollFirst() != null) {
				this.dropped.incrementAndGet();
			}
		}
	}

	/**
	 * The reads still held, oldest first — not necessarily every one since the process
	 * booted.
	 * @return the records
	 */
	public List<Read> reads() {
		return List.copyOf(this.reads);
	}

	/**
	 * The records as lines, in the order they happened. Nothing outside this addon asks
	 * for them today: the record is kept here and asserted by this module's test, and no
	 * run report prints it.
	 * @return the text, empty when nothing was read
	 */
	public String describe() {
		StringBuilder text = new StringBuilder();
		for (Read read : this.reads) {
			text.append("read ")
				.append(read.file())
				.append(" with ")
				.append(read.tool())
				.append(" under root ")
				.append(read.root())
				.append('\n');
		}
		int dropped = this.dropped.get();
		if (dropped > 0) {
			text.append("[read log capped: ")
				.append(dropped)
				.append(" older reads dropped to keep the most recent ")
				.append(this.reads.size())
				.append(", so this is not everything the run read.]\n");
		}
		return text.toString();
	}

	/**
	 * One answered read.
	 *
	 * @param file the file or directory that was touched
	 * @param tool the tool that answered, which is what distinguishes a listing from a
	 * read of the same path
	 * @param root the directory the tool was confined to when it answered
	 */
	public record Read(String file, String tool, String root) {
	}

}
