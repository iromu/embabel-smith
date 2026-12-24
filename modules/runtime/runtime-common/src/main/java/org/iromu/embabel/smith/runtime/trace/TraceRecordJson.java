/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.trace;

import org.iromu.embabel.smith.trace.TraceRecord;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

public class TraceRecordJson {

	private final ObjectMapper mapper;

	public TraceRecordJson() {
		this.mapper = new ObjectMapper();
	}

	public String serialize(TraceRecord record) {
		return this.mapper.writeValueAsString(record);
	}

	public TraceRecord deserialize(String line) {
		try {
			return this.mapper.readValue(line, TraceRecord.class);
		}
		catch (JacksonException ex) {
			throw new IllegalArgumentException("not a valid trace record: " + ex.getMessage(), ex);
		}
	}

}
