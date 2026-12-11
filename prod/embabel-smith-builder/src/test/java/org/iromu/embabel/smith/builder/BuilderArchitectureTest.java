/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

// Only production classes are analyzed: core's own tests legitimately reach into the feature packages.
class BuilderArchitectureTest {

	private static final JavaClasses BUILDER = new ClassFileImporter()
		.withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
		.importPackages("org.iromu.embabel.smith.builder");

	@Test
	void builderCoreDependsOnNoFeaturePackage() {
		noClasses().that()
			.resideInAPackage("org.iromu.embabel.smith.builder.core..")
			.should()
			.dependOnClassesThat()
			.resideInAnyPackage("org.iromu.embabel.smith.builder.blueprint..", "org.iromu.embabel.smith.builder.cli..",
					"org.iromu.embabel.smith.builder.eval..", "org.iromu.embabel.smith.builder.improve..",
					"org.iromu.embabel.smith.builder.lifecycle..", "org.iromu.embabel.smith.builder.publish..",
					"org.iromu.embabel.smith.builder.retrieval..", "org.iromu.embabel.smith.builder.skill..",
					"org.iromu.embabel.smith.builder.tools..")
			.check(BUILDER);
	}

}
