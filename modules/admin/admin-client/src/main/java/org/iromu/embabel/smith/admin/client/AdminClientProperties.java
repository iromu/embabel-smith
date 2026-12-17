/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.admin.client;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The client's knobs. The enabled flag is absent: {@code @ConditionalOnProperty} reads
 * it.
 *
 * @author Ivan Rodriguez
 */
@ConfigurationProperties(prefix = "embabel-smith.admin-client")
public class AdminClientProperties {

	// Blank means pull-only: the runtime registers nothing and pushes nothing.
	private String serverUrl = "";

	// Blank disables pushing: the registry merges by runtime id and refuses a push
	// that reports none.
	private String runtimeId = "";

	private Duration pushInterval = Duration.ofSeconds(5);

	public String getServerUrl() {
		return this.serverUrl;
	}

	public void setServerUrl(String serverUrl) {
		this.serverUrl = serverUrl;
	}

	public String getRuntimeId() {
		return this.runtimeId;
	}

	public void setRuntimeId(String runtimeId) {
		this.runtimeId = runtimeId;
	}

	public Duration getPushInterval() {
		return this.pushInterval;
	}

	public void setPushInterval(Duration pushInterval) {
		this.pushInterval = pushInterval;
	}

}
