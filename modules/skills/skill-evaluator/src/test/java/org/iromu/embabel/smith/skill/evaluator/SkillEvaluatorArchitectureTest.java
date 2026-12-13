/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.skill.evaluator;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

class SkillEvaluatorArchitectureTest {

	private static final JavaClasses SKILL_EVALUATOR = new ClassFileImporter()
		.withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
		.importPackages("org.iromu.embabel.smith.skill.evaluator");

	@Test
	void lowerLayersDoNotDependOnTheValidatorLayer() {
		noClasses().that()
			.resideInAnyPackage("org.iromu.embabel.smith.skill.evaluator.model..",
					"org.iromu.embabel.smith.skill.evaluator.spi..", "org.iromu.embabel.smith.skill.evaluator.util..")
			.should()
			.dependOnClassesThat()
			.resideInAPackage("org.iromu.embabel.smith.skill.evaluator.validator..")
			.check(SKILL_EVALUATOR);
	}

}
