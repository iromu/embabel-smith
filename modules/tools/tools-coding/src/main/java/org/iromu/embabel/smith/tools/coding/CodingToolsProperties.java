/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tools.coding;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The enabled flags are absent: {@code @ConditionalOnProperty} reads them.
 *
 * @author Ivan Rodriguez
 */
@ConfigurationProperties(prefix = "embabel-smith.tools")
public class CodingToolsProperties {

	private final Coding coding = new Coding();

	// Empty leaves the registry exactly as the two switches describe it.
	private Map<String, List<String>> expose = new LinkedHashMap<>();

	public Coding getCoding() {
		return this.coding;
	}

	public Map<String, List<String>> getExpose() {
		return this.expose;
	}

	public void setExpose(Map<String, List<String>> expose) {
		this.expose = expose;
	}

	public static class Coding {

		// Blank means the process's working directory, not the whole filesystem.
		private String root = "";

		// Read once at construction, so a read-only deployment never builds a writer.
		private boolean writes = false;

		private Duration commandTimeout = Duration.ofSeconds(60);

		private int maxOutputChars = 20_000;

		public String getRoot() {
			return this.root;
		}

		public void setRoot(String root) {
			this.root = root;
		}

		public boolean isWrites() {
			return this.writes;
		}

		public void setWrites(boolean writes) {
			this.writes = writes;
		}

		public Duration getCommandTimeout() {
			return this.commandTimeout;
		}

		public void setCommandTimeout(Duration commandTimeout) {
			this.commandTimeout = commandTimeout;
		}

		public int getMaxOutputChars() {
			return this.maxOutputChars;
		}

		public void setMaxOutputChars(int maxOutputChars) {
			this.maxOutputChars = maxOutputChars;
		}

	}

}
