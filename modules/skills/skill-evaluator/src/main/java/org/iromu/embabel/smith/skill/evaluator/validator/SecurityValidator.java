/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.evaluator.validator;

import java.nio.file.Path;

import org.iromu.embabel.smith.skill.evaluator.model.ValidationResult;
import org.iromu.embabel.smith.skill.evaluator.spi.ScannerRegistry;
import org.iromu.embabel.smith.skill.evaluator.spi.SecurityScanner;
import org.iromu.embabel.smith.skill.evaluator.spi.SkillspectorSecurityScanner;

public class SecurityValidator extends ValidatorBase {

	private final SecurityScanner scanner;

	/** ServiceLoader-registered engine, else the built-in skillspector CLI. */
	public SecurityValidator() {
		this(ScannerRegistry.security().load(new SkillspectorSecurityScanner()));
	}

	/**
	 * Use {@code scanner} for every skill instead of discovering an engine.
	 * @param scanner the engine to scan every skill with
	 */
	public SecurityValidator(SecurityScanner scanner) {
		this.scanner = scanner;
	}

	/**
	 * The engine this validator scans with.
	 * @return the scanner this instance was built with
	 */
	public SecurityScanner getScanner() {
		return this.scanner;
	}

	@Override
	public String getName() {
		return "Security Scan";
	}

	@Override
	public String getDescription() {
		return "Detect security vulnerabilities and PII/secrets";
	}

	public ValidationResult validateSecurityOnly(Path skillPath) {
		ValidationResult result = validateFolderOrSkill(skillPath, this::scanSecurity, "Security scanning");
		result.setValidatorName(getName());
		result.setValidatorDescription(getDescription());
		return result;
	}

	// The security command maps to validate_security_only; PiiScanner covers the other
	// half.
	@Override
	public ValidationResult validate(Path skillPath) {
		return validateSecurityOnly(skillPath);
	}

	ValidationResult scanSecurity(Path skillPath) {
		return this.scanner.scanSecurity(skillPath);
	}

}
