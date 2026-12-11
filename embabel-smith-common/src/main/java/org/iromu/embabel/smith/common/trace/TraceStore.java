/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.common.trace;

import java.util.List;

/**
 * The pluggable trace store SPI: append one {@link TraceRecord} per run, read them in
 * completion order.
 *
 * @author Ivan Rodriguez
 */
public interface TraceStore {

	/**
	 * Appends one record (one run), in completion order.
	 * @param record the trace record to append
	 */
	void append(TraceRecord record);

	/**
	 * Reads the records in completion order, plus any read warnings.
	 * @return the records in completion order plus the read warnings
	 */
	ReadResult read();

	/**
	 * The records read from the store plus the corrupt-line warnings (empty for non-file
	 * stores).
	 *
	 * @param records the records in completion order
	 * @param warnings the corrupt-line warnings, empty for non-file stores
	 */
	record ReadResult(List<TraceRecord> records, List<String> warnings) {
	}

}
