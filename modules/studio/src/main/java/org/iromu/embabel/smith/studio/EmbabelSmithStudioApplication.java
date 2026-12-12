/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;

@SpringBootApplication(exclude = { DataSourceAutoConfiguration.class, DataJpaRepositoriesAutoConfiguration.class })
public class EmbabelSmithStudioApplication {

	public static void main(String[] args) {
		// A dependency jar's spring.main.web-application-type=none is re-bound from the
		// environment; a system property outranks any classpath config.
		System.setProperty("spring.main.web-application-type", "SERVLET");
		new SpringApplicationBuilder(EmbabelSmithStudioApplication.class).run(args);
	}

}
