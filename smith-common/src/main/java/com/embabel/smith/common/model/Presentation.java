/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.common.model;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

/**
 * A pack's presentation declaration for its exported goal: the flow that renders the run
 * and the bindings that name the pack's data the flow presents. The declaration is the
 * pack's {@code a2ui.yml}, and a pack that carries none renders through the default
 * presentation.
 *
 * @param flow the flow name, one of the centrally-owned pattern set
 * @param bindings binding name to the pack-declared type the flow presents; empty for
 * flows derived wholly from the trace
 * @author Ivan Rodriguez
 */
@JsonInclude(Include.NON_NULL)
public record Presentation(String flow, Map<String, String> bindings) {

	public Presentation {
		bindings = (bindings != null) ? Map.copyOf(bindings) : Map.of();
	}
}
