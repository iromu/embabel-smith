/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;

/**
 * POC 28's web surface: a small, offline Spring Boot app that serves the interactive A2UI
 * showcase and the platform's own introspection endpoints.
 *
 * <p>
 * It serves a static page ({@code static/index.html}) that mounts the catalog showcase
 * and the follow-up run, and exposes two endpoints of its own — {@code GET /api/showcase}
 * (the wire messages for the showcase surface) and {@code POST /api/action} (the
 * follow-up run a submitted action starts). On top of those, the embabel-agent webmvc
 * starter registers the platform's introspection controllers, so the page can also read
 * {@code /api/v1/platform-info}. No model endpoint is required: {@code application.yml}
 * feeds unconfigured providers an inert, well-formed endpoint, so the platform boots
 * offline exactly as the runtime's does.
 *
 * <p>
 * Run (pick a free port; the default is 18028, override with {@code SERVER_PORT}): <pre>
 *   mvn -Ppoc -pl poc/poc-28-a2ui-generic-ui spring-boot:run
 *   # then open http://localhost:18028/
 * </pre>
 *
 * <p>
 * Servlet mode is stated as a system property rather than left to configuration: {@code
 * spring.main.web-application-type} is re-bound from the environment as the context
 * starts, so a system property outranks any {@code application.properties} a jar on the
 * classpath might ship.
 *
 * @author Ivan Rodriguez
 */
@SpringBootApplication
public class ShowcaseApplication {

	public static void main(String[] args) {
		System.setProperty("spring.main.web-application-type", WebApplicationType.SERVLET.name());
		new SpringApplicationBuilder(ShowcaseApplication.class).run(args);
	}

}
