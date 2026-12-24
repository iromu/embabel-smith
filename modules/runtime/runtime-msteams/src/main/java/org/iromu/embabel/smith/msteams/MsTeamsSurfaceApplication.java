/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.msteams;

import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.core.RePlanEventConfiguration;
import org.iromu.embabel.smith.runtime.core.ScriptEngineConfig;
import org.iromu.embabel.smith.runtime.core.ServedRunConfiguration;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Import;

// Servlet mode is a system property: spring.main.* is re-bound from the environment as
// the context starts, and a transitive jar ships an application.properties saying none.
// The run wiring is imported by name, as the A2A surface's launcher imports it: a second
// run-service bean would make injection ambiguous.
@SpringBootApplication
@EnableConfigurationProperties({ EmbabelSmithProperties.class, MsTeamsSurfaceProperties.class })
@Import({ RePlanEventConfiguration.class, ScriptEngineConfig.class, ServedRunConfiguration.class })
public class MsTeamsSurfaceApplication {

	public static void main(String[] args) {
		System.setProperty("spring.main.web-application-type", WebApplicationType.SERVLET.name());
		new SpringApplicationBuilder(MsTeamsSurfaceApplication.class).run(args);
	}

}
