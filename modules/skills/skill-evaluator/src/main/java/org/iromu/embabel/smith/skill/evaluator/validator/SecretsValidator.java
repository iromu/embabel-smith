/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.evaluator.validator;

import java.nio.file.Path;
import java.util.Objects;

import org.iromu.embabel.smith.skill.evaluator.model.ValidationResult;
import org.iromu.embabel.smith.skill.evaluator.spi.GitleaksSecretsScanner;
import org.iromu.embabel.smith.skill.evaluator.spi.ScannerRegistry;
import org.iromu.embabel.smith.skill.evaluator.spi.SecretsScanner;

public class SecretsValidator extends ValidatorBase {

	private final SecretsScanner scanner;

	public SecretsValidator() {
		this(ScannerRegistry.secrets().load(new GitleaksSecretsScanner()));
	}

	/**
	 * Test/integration seam: run the same folder logic against a given secrets engine.
	 * @param scanner the engine to scan with; {@code null} is rejected
	 */
	public SecretsValidator(SecretsScanner scanner) {
		this.scanner = Objects.requireNonNull(scanner, "scanner");
	}

	/**
	 * The engine this validator scans with.
	 * @return the scanner this instance was built with
	 */
	public SecretsScanner getScanner() {
		return this.scanner;
	}

	@Override
	public String getName() {
		return "Secrets Detection";
	}

	@Override
	public String getDescription() {
		return "Detect hardcoded secrets, API keys, and credentials using Gitleaks";
	}

	@Override
	public ValidationResult validate(Path skillPath) {
		ValidationResult result = validateFolderOrSkill(skillPath, this.scanner::scan, "Scanning for secrets in");
		result.setValidatorName(getName());
		result.setValidatorDescription(getDescription());
		return result;
	}

}
