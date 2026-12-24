/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.io;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * The single {@link ObjectMapper} used to (de)serialize agent spec YAML.
 *
 * <p>
 * Configured to omit null fields on write and to tolerate unknown fields on read, so the
 * reader can also ingest richer Embabel-emitted step files (which carry fields such as
 * {@code llm} that the pure {@code embabel-smith-common} model does not need to retain).
 *
 * @author Ivan Rodriguez
 */
public final class Yaml {

	private static final ObjectMapper MAPPER = YAMLMapper.builder()
		.changeDefaultPropertyInclusion((incl) -> incl.withValueInclusion(JsonInclude.Include.NON_NULL))
		.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
		.build();

	private Yaml() {
	}

	public static ObjectMapper mapper() {
		return MAPPER;
	}

}
