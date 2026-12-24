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
 * One agent a step declares under its {@code subagents} key — the name the deploy
 * resolves the agent by, and the optional input type the call consumes.
 *
 * @author Ivan Rodriguez
 */
public record SubagentSpec(@JsonProperty("name") String name, @JsonProperty("consuming") String consuming) {
}
