/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

/**
 * One tool-group declaration inside a pack's {@code tool-groups.yml}.
 *
 * @param description what the group is for, shown to the model; {@code null} falls back
 * to the role
 * @param provider who offers the group; {@code null} falls back to {@code embabel}
 * @param tools tool-name suffixes taken from the MCP clients — the match upstream's
 * {@code GroupConfig} makes, one entry per suffix
 * @author Ivan Rodriguez
 */
@JsonInclude(Include.NON_NULL)
public record ToolGroupDeclaration(String description, String provider, List<String> tools) {

	public ToolGroupDeclaration {
		tools = (tools != null) ? List.copyOf(tools) : List.of();
	}
}
