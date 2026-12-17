/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.build;

/**
 * The build input, mirroring the CLI's: exactly one of {@code description} and
 * {@code docsPath}, and a {@code target} of {@code agent-spec} (default) or
 * {@code skill}. {@code extract} runs the discovery prompt over the docs first, as the
 * CLI's {@code --extract} does.
 */
public record BuildRequest(String description, String outputSource, Integer maxRefine, Boolean overwrite, Boolean push,
		String model, String docsPath, Boolean extract, String target) {
}
