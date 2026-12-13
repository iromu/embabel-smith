/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.retrieval;

import java.util.List;

public record SpecEntry(String id, String name, String description, List<String> inputTypes, String outputType) {

	public SpecEntry {
		inputTypes = (inputTypes != null) ? List.copyOf(inputTypes) : List.of();
	}
}
