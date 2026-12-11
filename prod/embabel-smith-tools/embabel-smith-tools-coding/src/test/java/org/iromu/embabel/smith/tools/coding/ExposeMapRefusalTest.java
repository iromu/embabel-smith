/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An {@code ApplicationContextRunner} rather than a booted test class, because a context
 * that fails to start cannot be {@code @Autowired} into one.
 *
 * @author Ivan Rodriguez
 */
class ExposeMapRefusalTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withConfiguration(AutoConfigurations.of(CodingToolsAutoConfiguration.class));

	@Test
	@DisplayName("an entry outside the vocabulary refuses the boot, naming the property and the entry")
	void unknownEntryRefuses() {
		this.runner.withPropertyValues("embabel-smith.tools.expose.review=frobnicate")
			.run((context) -> expectRefusal("frobnicate", context));
	}

	@Test
	@DisplayName("and says what it will not do with a class name")
	void classNamedEntryRefusesAndSaysWhy() {
		this.runner.withPropertyValues("embabel-smith.tools.expose.review=com.example.WhateverToolGroup")
			.run((context) -> expectRefusal("com.example.WhateverToolGroup", context));
	}

	@Test
	@DisplayName("a role that names no capability refuses too, since it would register an empty group")
	void emptyCapabilityListRefuses() {
		this.runner.withPropertyValues("embabel-smith.tools.expose.review=")
			.run((context) -> expectRefusal("", context));
	}

	@Test
	@DisplayName("nothing configured is not a failure — the default boot has no composed roles at all")
	void nothingConfiguredBoots() {
		this.runner.run((context) -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBean("exposedToolGroups", List.class)).isEmpty();
		});
	}

	private void expectRefusal(String entry, AssertableApplicationContext context) {
		assertThat(context).hasFailed();
		Throwable failure = rootCause(context.getStartupFailure());
		assertThat(failure).isInstanceOf(IllegalStateException.class);
		assertThat(failure.getMessage()).contains("embabel-smith.tools.expose.review")
			.contains(entry)
			.contains(ExposedToolGroups.FILE_READ)
			.contains(ExposedToolGroups.SEARCH);
		if (entry.contains(".")) {
			assertThat(failure.getMessage()).contains("never from a class a property names");
		}
	}

	/**
	 * The deepest cause available, since a bean-method failure arrives wrapped.
	 * @param failure the startup failure, possibly nested
	 * @return the innermost cause, or the failure itself when it has none
	 */
	private static Throwable rootCause(Throwable failure) {
		Throwable cause = failure;
		while (cause.getCause() != null && cause.getCause() != cause) {
			cause = cause.getCause();
		}
		return cause;
	}

}
