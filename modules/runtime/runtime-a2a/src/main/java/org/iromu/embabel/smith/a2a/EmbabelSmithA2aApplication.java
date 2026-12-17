/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2a;

import org.iromu.embabel.smith.runtime.core.RePlanEventConfiguration;
import org.iromu.embabel.smith.runtime.core.ScriptEngineConfig;
import org.iromu.embabel.smith.runtime.core.ServedRunConfiguration;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Import;

// Not @SpringBootApplication: its component scan would register the surface past the enabled gate.
@SpringBootConfiguration
@EnableAutoConfiguration
@Import({ RePlanEventConfiguration.class, ScriptEngineConfig.class, ServedRunConfiguration.class })
public class EmbabelSmithA2aApplication {

	public static void main(String[] args) {
		// These keys are set before the context reads its config, so that neither a
		// classpath
		// application.properties nor the build's own reading of the surface can overrule
		// it.
		System.setProperty("spring.main.web-application-type", WebApplicationType.SERVLET.name());
		System.setProperty("embabel-smith.a2a.enabled",
				System.getenv().getOrDefault("EMBABEL_SMITH_A2A_ENABLED", "true"));
		System.setProperty("embabel-smith.admin-client.enabled",
				System.getenv().getOrDefault("EMBABEL_SMITH_ADMIN_CLIENT_ENABLED", "true"));
		// No argument is read here, and none is needed: the source, tier, trace location,
		// model endpoint and port all arrive from the environment, which is the contract
		// the container and every caller of this binary is written against.
		new SpringApplicationBuilder(EmbabelSmithA2aApplication.class).run(args);
	}

}
