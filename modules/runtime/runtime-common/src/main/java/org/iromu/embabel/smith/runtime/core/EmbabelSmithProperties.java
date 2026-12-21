/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.core;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The product's shared settings — the spec sources, the trust tier, the trace directory,
 * the shell layout and the skills folder — under one key set every surface reads instead
 * of a copy under its own name.
 *
 * @author Ivan Rodriguez
 */
@ConfigurationProperties(prefix = "embabel-smith")
public record EmbabelSmithProperties(List<String> source, String trustTier, String traceDir, String layout,
		String skillsDir) {

	// A second constructor here breaks Spring's binder, which then binds nothing: callers
	// state every component rather than reach for a shorter form.

	/**
	 * The skills folder a runtime scans for the skills every step may use, when none is
	 * stated.
	 */
	public static final String DEFAULT_SKILLS_DIR = "classpath:skills";

	/**
	 * The configured sources as stated — trimmed, blank entries dropped, never null.
	 * @return the configured sources, in the order they were stated
	 */
	public List<String> sources() {
		if (this.source == null) {
			return List.of();
		}
		List<String> cleaned = new ArrayList<>();
		for (String uri : this.source) {
			if (uri != null && !uri.isBlank()) {
				cleaned.add(uri.trim());
			}
		}
		return List.copyOf(cleaned);
	}

	/**
	 * The first configured source, or {@code fallback} when none is stated.
	 * @param fallback the source to use when none is configured
	 * @return the first configured source, or the fallback
	 */
	public String sourceOr(String fallback) {
		List<String> sources = this.sources();
		return sources.isEmpty() ? fallback : sources.get(0);
	}

	/**
	 * The configured trust tier as stated, or {@code fallback} when none is stated.
	 * @param fallback the tier to use when none is configured
	 * @return the configured tier, or the fallback
	 */
	public String trustTierOr(String fallback) {
		return (this.trustTier != null && !this.trustTier.isBlank()) ? this.trustTier.trim() : fallback;
	}

	/**
	 * The configured layout as stated, or {@code fallback} when none is stated.
	 * @param fallback the layout to use when none is configured
	 * @return the configured layout, or the fallback
	 */
	public String layoutOr(String fallback) {
		return (this.layout != null && !this.layout.isBlank()) ? this.layout.trim() : fallback;
	}

	/**
	 * The configured skills folder as stated, or {@link #DEFAULT_SKILLS_DIR} when none is
	 * stated.
	 * @return the folder every step of every agent is offered skills from
	 */
	public String skillsDirOr() {
		return (this.skillsDir != null && !this.skillsDir.isBlank()) ? this.skillsDir.trim() : DEFAULT_SKILLS_DIR;
	}

}
