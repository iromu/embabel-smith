/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * The admin server's launcher: a long-lived web application, no run arguments.
 *
 * @author Ivan Rodriguez
 */
@SpringBootApplication
public class EmbabelSmithAdminApplication {

	public static void main(String[] args) {
		SpringApplication.run(EmbabelSmithAdminApplication.class, args);
	}

}
