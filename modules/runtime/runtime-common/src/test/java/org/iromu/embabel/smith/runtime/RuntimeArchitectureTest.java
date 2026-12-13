/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

class RuntimeArchitectureTest {

	private static final JavaClasses RUNTIME = new ClassFileImporter()
		.withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
		.importPackages("org.iromu.embabel.smith.runtime");

	@Test
	void runtimeNeverDependsOnTheCompilationApi() {
		noClasses().that()
			.resideInAPackage("org.iromu.embabel.smith.runtime..")
			.should()
			.dependOnClassesThat()
			.resideInAnyPackage("javax.tools..", "java.compiler..")
			.check(RUNTIME);
	}

}
