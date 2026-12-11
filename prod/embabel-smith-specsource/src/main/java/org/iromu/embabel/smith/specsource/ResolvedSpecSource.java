/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specsource;

import java.nio.file.Path;
import java.util.List;

/**
 * {@code packs} holds only validation-passing packs; failures are named in
 * {@code warnings}.
 *
 * @author Ivan Rodriguez
 */
public record ResolvedSpecSource(Origin origin, List<ResolvedSpec> packs, List<String> warnings) {

	public ResolvedSpecSource {
		packs = (packs != null) ? List.copyOf(packs) : List.of();
		warnings = (warnings != null) ? List.copyOf(warnings) : List.of();
	}

	/** Where a source came from and where it materialized on this machine. */
	public record Origin(String uri, Path root) {
	}
}
