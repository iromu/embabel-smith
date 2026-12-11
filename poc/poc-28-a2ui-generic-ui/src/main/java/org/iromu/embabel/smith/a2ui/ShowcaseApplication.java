/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;

// A system property outranks any jar-bundled application.yml, so a dependency cannot silently override this SERVLET.
/**
 * POC 28's web surface: a small, offline Spring Boot app that serves the interactive A2UI
 * showcase.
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
