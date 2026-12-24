/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.scada;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The one admin-server the control room reads.
 *
 * @author Ivan Rodriguez
 */
@ConfigurationProperties(prefix = "scada.admin")
public record ScadaAdminProperties(String baseUrl) {
}
