/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.scada;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * POC 30's host: a small Spring Boot app that serves the static control-room panel and
 * its one aggregation endpoint. It reads a running admin-server over HTTP and runs no
 * agent, so it needs no model provider — the evidence depends on no product module, only
 * on that server's served JSON.
 *
 * @author Ivan Rodriguez
 */
@SpringBootApplication
@EnableConfigurationProperties(ScadaAdminProperties.class)
public class ScadaControlRoomApplication {

	public static void main(String[] args) {
		SpringApplication.run(ScadaControlRoomApplication.class, args);
	}

	@Bean
	ControlRoomFeed controlRoomFeed(ScadaAdminProperties properties) {
		return new ControlRoomFeed(properties.baseUrl());
	}

}
