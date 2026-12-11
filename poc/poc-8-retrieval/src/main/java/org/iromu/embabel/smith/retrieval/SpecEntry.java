/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.retrieval;

import java.util.List;

/**
 * A lightweight index entry for a spec in the registry.
 *
 * @author Ivan Rodriguez
 */
public record SpecEntry(String id, String name, String description, List<String> inputTypes, String outputType) {

	public SpecEntry {
		inputTypes = (inputTypes != null) ? List.copyOf(inputTypes) : List.of();
	}
}
