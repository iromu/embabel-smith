/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;

/**
 * Not {@code @SpringBootApplication}: its component scan would register the addon's
 * auto-configuration whatever its conditions said.
 *
 * @author Ivan Rodriguez
 */
@SpringBootConfiguration
@EnableAutoConfiguration
class CodingToolsTestApplication {

}
