/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

/**
 * A pack's MCP server declaration — its optional {@code mcp.json}, in the community's
 * universal MCP configuration shape: a root {@code mcpServers} mapping names to
 * declarations, the key the majority of MCP clients already use.
 *
 * @param mcpServers the declared servers, keyed by name; declaration order kept, because
 * the runtime connects them in that order
 * @author Ivan Rodriguez
 */
@JsonInclude(Include.NON_NULL)
public record PackMcpServers(Map<String, McpServerDeclaration> mcpServers) {

	/**
	 * The file a pack declares its MCP servers in; optional, like {@code references.yml}
	 * and {@code tool-groups.yml}.
	 */
	public static final String FILE = "mcp.json";

	public PackMcpServers {
		mcpServers = (mcpServers != null) ? Collections.unmodifiableMap(new LinkedHashMap<>(mcpServers)) : Map.of();
	}

}
