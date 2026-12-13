/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.ClassUtils;
import org.springframework.util.StringUtils;

// The library's own A2A auto-config is excluded unconditionally: two card handlers fail the boot.
// Ordered last on purpose: EnvironmentPostProcessors are sorted, and this one has to run
// after ConfigDataEnvironmentPostProcessor so the host's application.yml — and a test's
// inlined properties — are already in the environment when the existing exclusions are
// read and when embabel-smith.a2a.enabled is resolved.
@Order(Ordered.LOWEST_PRECEDENCE)
public class EmbabelSmithA2aEnvironmentPostProcessor implements EnvironmentPostProcessor {

	private static final String EXCLUDE_PROPERTY = "spring.autoconfigure.exclude";

	private static final String LIBRARY_AUTO_CONFIGURATION = "com.embabel.agent.autoconfigure.a2a.AgentA2AAutoConfiguration";

	private static final String EXCLUSION_SOURCE_NAME = "embabelSmithA2aAutoConfiguration";

	private static final String SURFACE_ENABLED_PROPERTY = "embabel-smith.a2a.enabled";

	private static final String WEB_APPLICATION_TYPE_PROPERTY = "spring.main.web-application-type";

	private static final String SERVER_PORT_PROPERTY = "server.port";

	private static final String SURFACE_SOURCE_NAME = "embabelSmithA2aSurface";

	/**
	 * The port a host gets when it turns the surface on without naming a port of its own.
	 */
	static final int DEFAULT_SERVER_PORT = 18090;

	@Override
	public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
		excludeLibraryAutoConfiguration(environment);
		contributeSurfaceDefaults(environment);
	}

	private void excludeLibraryAutoConfiguration(ConfigurableEnvironment environment) {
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

	private void contributeSurfaceDefaults(ConfigurableEnvironment environment) {
		if (!environment.getProperty(SURFACE_ENABLED_PROPERTY, Boolean.class, false)) {
			return;
		}
		// addLast, not addFirst: anything the host says about its own web application
		// type
		// or port — a config file, SERVER_PORT, SPRING_APPLICATION_JSON, a test's inlined
		// properties — outranks this contribution.
		environment.getPropertySources()
			.addLast(new MapPropertySource(SURFACE_SOURCE_NAME, Map.of(WEB_APPLICATION_TYPE_PROPERTY, "servlet",
					SERVER_PORT_PROPERTY, Integer.toString(DEFAULT_SERVER_PORT))));
	}

}
