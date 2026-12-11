/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.ui;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * POC 15 launcher — the visual spec-chain editor.
 *
 * @author Ivan Rodriguez
 */
@SpringBootApplication
public class ComposerUiApp {

	public static void main(String[] args) {
		// Force the servlet web app: POC 9's transitive embabel-agent-eval leaks an
		// application.properties with spring.main.web-application-type=none (it is a CLI
		// eval tool), which would otherwise make this builder UI boot as a non-web app
		// that exits after refresh. application.properties shadows it; this programmatic
		// set is a second layer.
		SpringApplication app = new SpringApplication(ComposerUiApp.class);
		app.setWebApplicationType(WebApplicationType.SERVLET);
		app.run(args);
	}

}
