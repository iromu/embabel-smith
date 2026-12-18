/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

/**
 * A pack's tool-group declaration — its optional {@code tool-groups.yml}.
 *
 * @param includes the declared groups, keyed by role; order kept, because the runtime
 * registers the groups in declaration order
 * @param excludes suffixes kept out of every declared group
 * @param version mirrors {@code ToolGroupsProperties.version}; the platform stamps 0.1.0
 * @param lazyInit mirrors {@code ToolGroupsProperties.lazyInit}; tools load on first use
 * @author Ivan Rodriguez
 */
@JsonInclude(Include.NON_NULL)
public record PackToolGroups(Map<String, ToolGroupDeclaration> includes, List<String> excludes, String version,
		Boolean lazyInit) {

	/**
	 * The file a pack declares its tool groups in; optional, like {@code references.yml}.
	 */
	public static final String FILE = "tool-groups.yml";

	public PackToolGroups {
		// Declaration order is kept the way a2ui.yml keeps its widgets': the runtime
		// registers the groups in the order they were declared, not a hashing order.
		includes = (includes != null) ? Collections.unmodifiableMap(new LinkedHashMap<>(includes)) : Map.of();
		excludes = (excludes != null) ? List.copyOf(excludes) : List.of();
	}
}
