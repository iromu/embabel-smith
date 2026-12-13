/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.evaluator.spi;

import java.nio.file.Path;

import org.iromu.embabel.smith.skill.evaluator.model.ValidationResult;

// Unavailable engines must mark the scan incomplete rather than throw.
public interface SecretsScanner {

	/**
	 * Scanner name recorded via {@link ValidationResult#recordScanner}.
	 * @return the engine's display name
	 */
	String getName();

	/**
	 * Whether the backing engine can run at all.
	 * @return {@code true} when the engine has what it needs to scan
	 */
	boolean isAvailable();

	ValidationResult scan(Path skillPath);

}
