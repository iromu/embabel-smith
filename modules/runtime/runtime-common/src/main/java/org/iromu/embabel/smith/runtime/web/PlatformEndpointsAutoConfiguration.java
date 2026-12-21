/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.web;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Registers the gate over the endpoints {@code embabel-agent-starter-webmvc} serves, in
 * every host that carries them: the condition names the library's unconditional
 * introspection controller, so a host without the starter — studio, the CLI, a test slice
 * that never pulled the webmvc jar — never sees the gate, and a host with it serves the
 * switches whether it asks for them or not.
 *
 * @author Ivan Rodriguez
 */
@AutoConfiguration
@ConditionalOnClass(name = "com.embabel.agent.web.rest.PlatformInfoController")
@EnableConfigurationProperties(PlatformEndpointsProperties.class)
public class PlatformEndpointsAutoConfiguration {

	@Bean
	public PlatformEndpointsGate platformEndpointsGate(PlatformEndpointsProperties properties) {
		return new PlatformEndpointsGate(properties);
	}

	@Bean
	public WebMvcConfigurer platformEndpointsInterceptorRegistration(PlatformEndpointsGate gate) {
		return new WebMvcConfigurer() {
			@Override
			public void addInterceptors(InterceptorRegistry registry) {
				registry.addInterceptor(gate)
					.addPathPatterns("/api/v1/platform-info", "/api/v1/platform-info/**", "/api/v1/process/**",
							"/events/process/**");
			}
		};
	}

}
