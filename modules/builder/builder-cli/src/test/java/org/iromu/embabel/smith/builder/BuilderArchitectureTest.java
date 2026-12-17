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

	// The built-in test filter knows build-directory paths, not jars, and the library
	// ships its
	// fixtures as a test-jar: without the second option its fixtures would be read as
	// production.
	private static final JavaClasses BUILDER = new ClassFileImporter()
		.withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
		.withImportOption(location -> !location.toString().contains("-tests.jar"))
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

	// Every model call goes through the Embabel layer (docs/architecture/model-layer.md);
	// the
	// bytecode check also catches a fully-qualified use, which an import-text scan
	// misses.
	@Test
	void noProductionClassDependsOnTheJdkHttpClient() {
		noClasses().should().dependOnClassesThat().resideInAnyPackage("java.net.http..").check(BUILDER);
	}

}
