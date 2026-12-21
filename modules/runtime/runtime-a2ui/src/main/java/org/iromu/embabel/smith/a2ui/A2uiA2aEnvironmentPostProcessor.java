/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.ClassUtils;
import org.springframework.util.StringUtils;

// The library's own A2A auto-config is excluded unconditionally: its unconditional card
// handler would put a second mapping on /a2a, and this module wires its own card and
// request handlers behind the library's endpoint registrar. Ordered last on purpose:
// EnvironmentPostProcessors are sorted, and this one has to run after
// ConfigDataEnvironmentPostProcessor so the host's application.yml — and a test's inlined
// properties — are already in the environment when the existing exclusions are read.
@Order(Ordered.LOWEST_PRECEDENCE)
public class A2uiA2aEnvironmentPostProcessor implements EnvironmentPostProcessor {

	private static final String EXCLUDE_PROPERTY = "spring.autoconfigure.exclude";

	private static final String LIBRARY_AUTO_CONFIGURATION = "com.embabel.agent.autoconfigure.a2a.AgentA2AAutoConfiguration";

	private static final String EXCLUSION_SOURCE_NAME = "embabelSmithA2uiA2aExclusions";

	@Override
	public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
		if (!ClassUtils.isPresent(LIBRARY_AUTO_CONFIGURATION, getClass().getClassLoader())) {
			return;
		}
		String existing = environment.getProperty(EXCLUDE_PROPERTY, String.class, "");
		if (StringUtils.commaDelimitedListToSet(existing).contains(LIBRARY_AUTO_CONFIGURATION)) {
			return;
		}
		String exclusions = existing.isBlank() ? LIBRARY_AUTO_CONFIGURATION
				: existing + "," + LIBRARY_AUTO_CONFIGURATION;
		environment.getPropertySources()
			.addFirst(new MapPropertySource(EXCLUSION_SOURCE_NAME, Map.of(EXCLUDE_PROPERTY, exclusions)));
	}

}
