/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.evaluator.spi;

import java.nio.file.Path;

import org.iromu.embabel.smith.skill.evaluator.model.ValidationResult;

// Unavailable engines must mark their scan incomplete.
public interface SecurityScanner {

	String getName();

	boolean isAvailable();

	ValidationResult scanSecurity(Path skillPath);

}
