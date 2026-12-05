/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.studio;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;

/**
 * Entry point of the studio: the production cores behind a REST surface and a Vue 3 +
 * Quasar web UI. Storage is bound programmatically by
 * {@link com.embabel.smith.studio.storage.StorageContext}, so the datasource and JPA
 * auto-configurations are excluded — no Spring-managed {@code DataSource} or
 * {@code EntityManagerFactory} bean may exist.
 * <p>
 * The web application type is forced to servlet by a system property rather than by this
 * module's {@code application.yml}: the embabel-agent-eval jar ships its own
 * {@code spring.main.web-application-type=none}, and Spring Boot 4 re-binds
 * {@code spring.main.*} from the environment, so a programmatic {@code .web(...)} value
 * would be overridden. A system property outranks any classpath config file.
 *
 * @author Ivan Rodriguez
 */
@SpringBootApplication(exclude = { DataSourceAutoConfiguration.class, DataJpaRepositoriesAutoConfiguration.class })
public class SmithStudioApplication {

	public static void main(String[] args) {
		// A system property, not application.yml: see the class javadoc.
		System.setProperty("spring.main.web-application-type", "SERVLET");
		new SpringApplicationBuilder(SmithStudioApplication.class).run(args);
	}

}
