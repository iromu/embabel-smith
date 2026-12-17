/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

// Mirrors studio's rule: a bytecode dependency check also catches a fully-qualified
// java.net.http use, which an import-text scan misses.
class AdminServerArchitectureTest {

	private static final JavaClasses ADMIN_SERVER = new ClassFileImporter()
		.withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
		.importPackages("org.iromu.embabel.smith.admin.server");

	@Test
	void noProductionClassDependsOnTheJdkHttpClient() {
		noClasses().should().dependOnClassesThat().resideInAnyPackage("java.net.http..").check(ADMIN_SERVER);
	}

}
