/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonInclude(Include.NON_NULL)
/**
 * The agent spec manifest — declared in {@code manifest.yml}.
 *
 * @author Ivan Rodriguez
 */

public record AgentSpecManifest(@JsonProperty("name") String name, @JsonProperty("version") String version,
		@JsonProperty("defaultPlanner") String defaultPlanner, @JsonProperty("defaultModel") String defaultModel,
		@JsonProperty("sampleInput") String sampleInput) {

	public AgentSpecManifest(String name, String version) {
		this(name, version, null, null, null);
	}

	public AgentSpecManifest(String name, String version, String defaultPlanner, String defaultModel) {
		this(name, version, defaultPlanner, defaultModel, null);
	}
}
