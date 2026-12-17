/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.cli;

import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

// Web mode NONE is a system property: it outranks every config file a jar on the classpath might ship.
@SpringBootApplication
@EnableConfigurationProperties(EmbabelSmithProperties.class)
public class EmbabelSmithCliApplication {

	public static void main(String[] args) {
		System.setProperty("spring.main.web-application-type", WebApplicationType.NONE.name());
		new SpringApplicationBuilder(EmbabelSmithCliApplication.class).run(args);
	}

}
