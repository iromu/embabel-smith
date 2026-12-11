/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.improve;

import java.util.ArrayList;
import java.util.List;

import org.iromu.embabel.smith.common.trace.TraceRecord;
import org.iromu.embabel.smith.common.trace.TraceStore;

class InMemoryTraceStore implements TraceStore {

	private final List<TraceRecord> records = new ArrayList<>();

	@Override
	public void append(TraceRecord record) {
		this.records.add(record);
	}

	@Override
	public ReadResult read() {
		return new ReadResult(List.copyOf(this.records), List.of());
	}

}
