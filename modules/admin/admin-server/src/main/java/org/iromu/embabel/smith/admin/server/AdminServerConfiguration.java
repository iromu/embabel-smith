/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server;

import java.nio.file.Path;

import org.iromu.embabel.smith.admin.server.registry.RegistryStore;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * The server's wiring: the registry store over the configured directory, and the
 * scheduling the fleet probe runs on.
 *
 * @author Ivan Rodriguez
 */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(AdminServerProperties.class)
public class AdminServerConfiguration {

	@Bean
	public RegistryStore registryStore(AdminServerProperties properties) {
		return new RegistryStore(storeDirectory(properties.getDir()));
	}

	static Path storeDirectory(String dir) {
		return ((dir != null) && !dir.isBlank()) ? Path.of(dir.trim())
				: Path.of(System.getProperty("user.home"), ".embabel-smith", "admin");
	}

}
