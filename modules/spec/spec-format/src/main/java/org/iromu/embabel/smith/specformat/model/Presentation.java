/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.model;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

/**
 * A pack's presentation declaration for its exported goal — its {@code a2ui.yml}.
 *
 * @author Ivan Rodriguez
 */
@JsonInclude(Include.NON_NULL)
public record Presentation(String flow, Map<String, String> bindings) {

	public Presentation {
		bindings = (bindings != null) ? Map.copyOf(bindings) : Map.of();
	}
}
