/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.util.Map;

/**
 * A pack's presentation declaration, as the POC reads it: one flow name from the fixed
 * set, plus the bindings that name the pack-declared types the flow presents. The format
 * itself does not carry this yet — the POC hand-writes it beside each trace fixture.
 *
 * @param flow the flow name, one of the centrally-owned pattern set
 * @param bindings binding name to pack-declared type name; empty for flows derived wholly
 * from the trace
 * @author Ivan Rodriguez
 */
public record Presentation(String flow, Map<String, String> bindings) {

	public Presentation {
		bindings = (bindings != null) ? Map.copyOf(bindings) : Map.of();
	}
}
