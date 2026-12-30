/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specsource;

import java.nio.file.Path;
import java.util.List;

/**
 * {@code specs} holds only validation-passing specs; failures are named in
 * {@code warnings}.
 *
 * @author Ivan Rodriguez
 */
public record ResolvedSpecSource(Origin origin, List<ResolvedSpec> specs, List<String> warnings) {

	public ResolvedSpecSource {
		specs = (specs != null) ? List.copyOf(specs) : List.of();
		warnings = (warnings != null) ? List.copyOf(warnings) : List.of();
	}

	/** Where a source came from and where it materialized on this machine. */
	public record Origin(String uri, Path root) {
	}
}
