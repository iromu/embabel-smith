/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

// Servlet mode is a system property: spring.main.* is re-bound from the environment as the context starts.
@SpringBootApplication
@EnableConfigurationProperties({ EmbabelSmithProperties.class, GreetingsProperties.class })
public class A2uiSurfaceApplication {

	public static void main(String[] args) {
		System.setProperty("spring.main.web-application-type", WebApplicationType.SERVLET.name());
		// The admin client's flag is a system property like the servlet mode: the native
		// build decides the conditional beans from it at build time.
		System.setProperty("embabel-smith.admin-client.enabled",
				System.getenv().getOrDefault("EMBABEL_SMITH_ADMIN_CLIENT_ENABLED", "true"));
		new SpringApplicationBuilder(A2uiSurfaceApplication.class).run(args);
	}

}
