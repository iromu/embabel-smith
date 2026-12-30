/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.trace;

import java.util.List;
import java.util.Optional;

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
	 * The record for the run id, or empty when no record carries it. The default reads
	 * every record; a store that can look a record up by id — without deserializing the
	 * ones that cannot match — should override, because status polls hit this per call.
	 * @param runId the run id to find
	 * @return the record for the run id, or empty
	 */
	default Optional<TraceRecord> findRun(String runId) {
		return read().records().stream().filter((record) -> runId.equals(record.runId())).findFirst();
	}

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
