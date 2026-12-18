/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

/**
 * One MCP server inside a pack's {@code mcp.json} — a transport with the fields that
 * transport takes; the schema lives in {@code docs/reference/spec-format.md}.
 *
 * @author Ivan Rodriguez
 */
@JsonInclude(Include.NON_NULL)
public record McpServerDeclaration(String type, String command, List<String> args, Map<String, String> env, String url,
		Map<String, String> headers, Boolean enabled) {

	public McpServerDeclaration {
		args = (args != null) ? List.copyOf(args) : List.of();
		env = (env != null) ? Map.copyOf(env) : Map.of();
		headers = (headers != null) ? Map.copyOf(headers) : Map.of();
		enabled = (enabled != null) ? enabled : Boolean.TRUE;
	}

}
