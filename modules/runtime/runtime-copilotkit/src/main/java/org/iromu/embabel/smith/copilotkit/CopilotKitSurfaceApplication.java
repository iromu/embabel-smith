/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.copilotkit;

import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

// Servlet mode is a system property: spring.main.* is re-bound from the environment as the context starts.
@SpringBootApplication
@EnableConfigurationProperties({ EmbabelSmithProperties.class, CopilotKitChatProperties.class })
public class CopilotKitSurfaceApplication {

	public static void main(String[] args) {
		System.setProperty("spring.main.web-application-type", WebApplicationType.SERVLET.name());
		new SpringApplicationBuilder(CopilotKitSurfaceApplication.class).run(args);
	}

}
