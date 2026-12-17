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
 * A pack's presentation declaration for its exported goal — its {@code a2ui.yml}.
 *
 * @author Ivan Rodriguez
 */
@JsonInclude(Include.NON_NULL)
public record Presentation(String flow, Map<String, String> bindings, Map<String, ResponseWidget> response) {

	/**
	 * A declaration without a {@code response} mapping — every pre-response call site.
	 * @param flow the presentation flow
	 * @param bindings the flow's bindings, or {@code null} for none
	 */
	public Presentation(String flow, Map<String, String> bindings) {
		this(flow, bindings, null);
	}

	public Presentation {
		bindings = (bindings != null) ? Map.copyOf(bindings) : Map.of();
		// Asymmetric with bindings on purpose: a null response means "none declared" and
		// is omitted from the file, while an empty map would serialize as response: {}.
		// The copy keeps declaration order, not Map.copyOf's hashing: the surface renders
		// the widgets in the order a2ui.yml declares them.
		response = (response != null) ? Collections.unmodifiableMap(new LinkedHashMap<>(response)) : null;
	}
}
