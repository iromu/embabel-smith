/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.server;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The server's knobs: the registry store's directory, blank falling back to
 * {@code ~/.embabel-smith/admin}.
 *
 * @author Ivan Rodriguez
 */
@ConfigurationProperties(prefix = "embabel-smith.admin")
public class AdminServerProperties {

	private String dir = "";

	public String getDir() {
		return this.dir;
	}

	public void setDir(String dir) {
		this.dir = dir;
	}

}
