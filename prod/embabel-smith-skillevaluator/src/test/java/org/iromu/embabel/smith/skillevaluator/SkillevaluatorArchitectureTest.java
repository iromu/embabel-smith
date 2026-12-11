/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skillevaluator;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

class SkillevaluatorArchitectureTest {

	private static final JavaClasses SKILLEVALUATOR = new ClassFileImporter()
		.withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
		.importPackages("org.iromu.embabel.smith.skillevaluator");

	@Test
	void lowerLayersDoNotDependOnTheValidatorLayer() {
		noClasses().that()
			.resideInAnyPackage("org.iromu.embabel.smith.skillevaluator.model..",
					"org.iromu.embabel.smith.skillevaluator.spi..", "org.iromu.embabel.smith.skillevaluator.util..")
			.should()
			.dependOnClassesThat()
			.resideInAPackage("org.iromu.embabel.smith.skillevaluator.validator..")
			.check(SKILLEVALUATOR);
	}

}
