/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.evaluator.spi;

import java.nio.file.Path;
import java.util.List;

public interface SecretsScannerTool {

	/**
	 * Human-readable tool name as it appears in user-facing messages (Python
	 * {@code ExternalTool.name}).
	 * @return the tool's display name, as user-facing messages state it
	 */
	String name();

	/**
	 * Hint shown when the executable cannot be resolved.
	 * @return the instructions to give the user so they can install the tool
	 */
	String installHint();

	/**
	 * Whether the executable can be resolved at all.
	 * @return {@code true} when the executable is present
	 */
	boolean isAvailable();

	/**
	 * Version string reported by the tool, or null.
	 * @return the version the tool reported, or {@code null} when it could not be read
	 */
	String version();

	RunResult run(List<String> args, Path cwd);

	record RunResult(boolean success, String stdout, String stderr, int exitCode, String errorMessage) {
	}

}
