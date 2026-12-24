/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * The server's wiring: the scheduling the fleet probe runs on. The registry and the
 * telemetry ring live in memory, so there is no store to wire.
 *
 * @author Ivan Rodriguez
 */
@Configuration
@EnableScheduling
public class AdminServerConfiguration {

}
