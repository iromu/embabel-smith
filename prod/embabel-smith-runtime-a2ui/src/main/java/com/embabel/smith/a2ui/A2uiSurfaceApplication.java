/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.a2ui;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;

/**
 * The A2UI surface's web application: a small Spring Boot app that boots the Embabel
 * {@code AgentPlatform}, runs the runtime's engine in-process, and serves the one browser
 * surface that renders a run of any installed pack.
 *
 * <p>
 * The surface is static assets ({@code static/index.html} and its page logic) served by
 * this module itself, over the engine it runs in-process, so the page and its run request
 * are same-origin and need no cross-origin configuration and no second service. The
 * runtime stays surfaceless — every browser-facing endpoint lives here.
 *
 * <p>
 * Servlet mode is stated as a system property rather than left to configuration:
 * {@code spring.main.web-application-type} is re-bound from the environment as the
 * context starts, so a programmatic {@code .web(…)} value can be overridden by a config
 * file a jar on the classpath might ship, while a system property outranks every config
 * file. This is the same route the runtime's and the studio's launchers take.
 *
 * @author Ivan Rodriguez
 */
@SpringBootApplication
public class A2uiSurfaceApplication {

	public static void main(String[] args) {
		System.setProperty("spring.main.web-application-type", WebApplicationType.SERVLET.name());
		new SpringApplicationBuilder(A2uiSurfaceApplication.class).run(args);
	}

}
