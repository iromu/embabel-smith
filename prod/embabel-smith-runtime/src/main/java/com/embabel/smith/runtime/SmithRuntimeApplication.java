/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.runtime;

import com.embabel.smith.runtime.core.RePlanEventConfiguration;
import com.embabel.smith.runtime.core.ServedRunConfiguration;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Import;

/**
 * Spring entry point of the runtime product: a long-lived web application that boots the
 * Embabel {@code AgentPlatform} (model endpoint fully env-driven, see
 * {@code application.yml}) and serves the runs it performs — over A2A at {@code /a2a},
 * and over the platform's own introspection endpoints — until it is asked to stop.
 *
 * <p>
 * <b>This launcher takes no run arguments.</b> A run arrives as a request against the
 * served surface, driven one at a time through {@link AgentSpecRunService}; there is no
 * run-and-exit command because one AOT-frozen artifact cannot both run-and-exit and
 * serve-and-stay-up ({@code docs/architecture/runtime.md}).
 *
 * <p>
 * <b>The two properties below are set here rather than left to
 * {@code application.yml}.</b> Servlet mode is a system property for the same reason the
 * studio states it as one: {@code spring.main.*} is re-bound from the environment as the
 * context starts, so a programmatic {@code .web(…)} value can be overridden by a
 * {@code web-application-type: none} that some jar on the classpath ships, while a system
 * property outranks every config file. The A2A flag is a system property so that it is
 * already set when the native build evaluates the surface's conditions, which is the
 * difference between a compiled runtime that answers {@code /a2a} and one that answers it
 * only under a JVM. It passes the environment's answer through where the environment has
 * one — {@code SMITH_A2A_ENABLED} still says otherwise — and defaults to on, because
 * serving runs is what this product is for rather than an add-on a host has to remember
 * to ask for.
 *
 * <p>
 * The re-plan listener is imported rather than left to the component scan because the
 * platform only fans process events to an {@code AgenticEventListener} it was handed as a
 * bean, and a run that asked for a new plan has to say so on the boot that ran it.
 *
 * @author Ivan Rodriguez
 */
@Import({ RePlanEventConfiguration.class, ServedRunConfiguration.class })
@SpringBootApplication
public class SmithRuntimeApplication {

	public static void main(String[] args) {
		// See the class javadoc: both keys are set before the context reads its config,
		// so that neither a classpath application.properties nor the build's own reading
		// of the surface can overrule what this launcher states.
		System.setProperty("spring.main.web-application-type", WebApplicationType.SERVLET.name());
		System.setProperty("smith.a2a.enabled", System.getenv().getOrDefault("SMITH_A2A_ENABLED", "true"));
		// No argument is read here, and none is needed: the source, tier, trace location,
		// model endpoint and port all arrive from the environment, which is the contract
		// the container and every caller of this binary is written against.
		new SpringApplicationBuilder(SmithRuntimeApplication.class).run(args);
	}

}
