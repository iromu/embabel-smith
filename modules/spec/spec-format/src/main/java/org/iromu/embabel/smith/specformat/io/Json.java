/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.io;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The single {@link ObjectMapper} used to (de)serialize agent spec JSON — the one format
 * file that is not YAML, {@code mcp.json}.
 *
 * @author Ivan Rodriguez
 */
public final class Json {

	private static final ObjectMapper MAPPER = new ObjectMapper()
		.setSerializationInclusion(JsonInclude.Include.NON_NULL)
		.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

	private Json() {
	}

	public static ObjectMapper mapper() {
		return MAPPER;
	}

}
