/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package com.embabel.smith.tools.coding;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;

/**
 * The configuration this module's {@code @SpringBootTest} classes boot into.
 *
 * <p>
 * Not {@code @SpringBootApplication}: its component scan of this package would register
 * {@link CodingToolsAutoConfiguration} whatever its conditions said.
 * {@code @EnableAutoConfiguration} alone brings the addon in through
 * {@code META-INF/spring/...AutoConfiguration.imports}, the route a host uses. No Embabel
 * platform starter is on this classpath, so the context is Boot's auto-configurations
 * plus this addon.
 *
 * @author Ivan Rodriguez
 */
@SpringBootConfiguration
@EnableAutoConfiguration
class CodingToolsTestApplication {

}
