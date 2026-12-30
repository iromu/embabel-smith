/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.trace;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import org.iromu.embabel.smith.trace.TraceRecord;
import org.iromu.embabel.smith.trace.TraceStore;

// No locking beyond SYNC appends: v1 is single-process per host; readers skip corrupt lines with a warning.
public class JsonlTraceStore implements TraceStore {

	private final Path file;

	private final TraceRecordJson codec = new TraceRecordJson();

	public JsonlTraceStore(Path file) {
		this.file = file;
	}

	/**
	 * The default trace file: {@code ~/.embabel-smith/traces/runs.jsonl}.
	 * @return the default trace file path
	 */
	public static Path defaultPath() {
		return Path.of(System.getProperty("user.home"), ".embabel-smith", "traces", "runs.jsonl");
	}

	public Path file() {
		return this.file;
	}

	/**
	 * Appends one record as one line, creating the parent directory on first write.
	 * @param record the trace record to append
	 */
	public void append(TraceRecord record) {
		Objects.requireNonNull(record, "a trace record cannot be null: the store would append the line 'null',"
				+ " which read() parses back without a warning");
		try {
			if (this.file.getParent() != null) {
				Files.createDirectories(this.file.getParent());
			}
			Files.writeString(this.file, this.codec.serialize(record) + System.lineSeparator(),
					StandardOpenOption.CREATE, StandardOpenOption.APPEND, StandardOpenOption.SYNC);
		}
		catch (IOException ex) {
			throw new UncheckedIOException("cannot append trace record to " + this.file, ex);
		}
	}

	/**
	 * Reads the store in completion order. Corrupt (non-blank, unparseable) lines are
	 * skipped and reported in {@link ReadResult#warnings()}.
	 * @return the records in completion order plus the corrupt-line warnings
	 */
	public ReadResult read() {
		List<TraceRecord> records = new ArrayList<>();
		List<String> warnings = new ArrayList<>();
		if (!Files.isRegularFile(this.file)) {
			return new ReadResult(List.of(), List.of());
		}
		try (Stream<String> lines = Files.lines(this.file)) {
			AtomicInteger lineNumber = new AtomicInteger();
			lines.forEach((line) -> {
				int n = lineNumber.incrementAndGet();
				if (line.isBlank()) {
					return;
				}
				try {
					records.add(this.codec.deserialize(line));
				}
				catch (IllegalArgumentException ex) {
					warnings.add("skipping corrupt line " + n + ": " + ex.getMessage());
				}
			});
		}
		catch (IOException ex) {
			throw new UncheckedIOException("cannot read trace store " + this.file, ex);
		}
		return new ReadResult(List.copyOf(records), List.copyOf(warnings));
	}

	/**
	 * The record for the run id, in completion order, or empty. A line that does not
	 * carry the id cannot hold its record, so only candidate lines are deserialized: a
	 * status poll parses the candidates, not the whole store.
	 * @param runId the run id to find
	 * @return the record for the run id, or empty
	 */
	@Override
	public Optional<TraceRecord> findRun(String runId) {
		if (!Files.isRegularFile(this.file)) {
			return Optional.empty();
		}
		try (Stream<String> lines = Files.lines(this.file)) {
			Iterator<String> it = lines.iterator();
			while (it.hasNext()) {
				String line = it.next();
				if (!line.contains(runId)) {
					continue;
				}
				try {
					TraceRecord record = this.codec.deserialize(line);
					if (runId.equals(record.runId())) {
						return Optional.of(record);
					}
				}
				catch (IllegalArgumentException corrupt) {
					// A corrupt candidate line reads as no match, as read() skips it.
				}
			}
		}
		catch (IOException ex) {
			throw new UncheckedIOException("cannot read trace store " + this.file, ex);
		}
		return Optional.empty();
	}

}
