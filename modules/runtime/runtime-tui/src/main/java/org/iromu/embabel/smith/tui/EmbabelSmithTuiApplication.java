/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tui;

import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.runtime.theme.EmbabelSmithTheme;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties({ EmbabelSmithTheme.class, EmbabelSmithProperties.class })
public class EmbabelSmithTuiApplication {

	public static void main(String[] args) throws Exception {
		if (System.console() == null) {
			System.err.println("""
					The runtime TUI is a full-screen terminal app and needs a real terminal.
					This process has no attached console: it was launched from an IDE Run console
					or with piped stdio, and a TUI can neither draw to nor read keys from pipes.
					Run it from a real terminal instead: in IDEA use the Terminal tool window
					(Alt+F12), or from the repository root run  make run-tui.""");
			System.exit(1);
		}
		// A system property outranks every config file a jar on the classpath might ship.
		System.setProperty("spring.main.web-application-type", WebApplicationType.NONE.name());
		var context = new SpringApplicationBuilder(EmbabelSmithTuiApplication.class).run(args);
		try {
			context.getBean(TuiSurface.class).run();
		}
		finally {
			context.close();
		}
	}

}
