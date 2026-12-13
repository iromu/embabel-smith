/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * What the published file tools read: file, tool and root, because a path alone describes
 * an event a run cannot check. Writes and refusals record nothing — the log means "what
 * the run saw".
 *
 * @author Ivan Rodriguez
 */
public final class ReadPathLog {

	// Walks are reads too: a listing names what is in the root without reading contents.
	public static final Set<String> READ_TOOLS = Set.of("readFile", "listFiles", "findFiles", "findPatternInProject",
			"fileSize", "fileCount");

	// Stated so the test can assert the two lists cover the offered surface.
	public static final Set<String> WRITE_TOOLS = Set.of("createFile", "writeFile", TargetedEditTool.EDIT_FILE,
			"appendFile", "delete", "createDirectory");

	// The bean outlives every run; a dropped count is stated, never inferred.
	public static final int MAX_RECORDS = 1000;

	private final Deque<Read> reads = new LinkedBlockingDeque<>(MAX_RECORDS);

	private final AtomicInteger dropped = new AtomicInteger();

	public static boolean records(String toolName) {
		return READ_TOOLS.contains(toolName);
	}

	void record(String file, String tool, String root) {
		Read entry = new Read(file, tool, root);
		while (!this.reads.offerLast(entry)) {
			// Only an eviction that happened counts toward the dropped total.
			if (this.reads.pollFirst() != null) {
				this.dropped.incrementAndGet();
			}
		}
	}

	public List<Read> reads() {
		return List.copyOf(this.reads);
	}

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

	public record Read(String file, String tool, String root) {
	}

}
