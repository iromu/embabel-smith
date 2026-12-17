/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.theme;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The product's theme — the deep-space palette and the welcome banner — under one key set
 * every surface reads instead of a copy under its own name.
 *
 * @author Ivan Rodriguez
 */
@ConfigurationProperties(prefix = "embabel-smith.theme")
public record EmbabelSmithTheme(String primary, String accent, String border, String page, String surface, String ink,
		String inkMuted, String success, String failure, String bannerTitle, String bannerTagline) {

	public EmbabelSmithTheme {
		primary = orDefault(primary, EmbabelSmithPalette.PRIMARY);
		accent = orDefault(accent, EmbabelSmithPalette.ACCENT);
		border = orDefault(border, EmbabelSmithPalette.BORDER);
		page = orDefault(page, EmbabelSmithPalette.PAGE);
		surface = orDefault(surface, EmbabelSmithPalette.SURFACE);
		ink = orDefault(ink, EmbabelSmithPalette.INK);
		inkMuted = orDefault(inkMuted, EmbabelSmithPalette.INK_MUTED);
		success = orDefault(success, EmbabelSmithPalette.SUCCESS);
		failure = orDefault(failure, EmbabelSmithPalette.FAILURE);
	}

	/**
	 * The theme with every key at its default: the deep-space palette, no banner copy.
	 * @return the all-defaults theme
	 */
	public static EmbabelSmithTheme deepSpace() {
		return new EmbabelSmithTheme(null, null, null, null, null, null, null, null, null, null, null);
	}

	/**
	 * The configured banner title, or {@code fallback} when none is stated.
	 * @param fallback the title to use when none is configured
	 * @return the configured title, or the fallback
	 */
	public String bannerTitleOr(String fallback) {
		return (this.bannerTitle != null && !this.bannerTitle.isBlank()) ? this.bannerTitle.trim() : fallback;
	}

	/**
	 * The configured banner tagline, or {@code fallback} when none is stated.
	 * @param fallback the tagline to use when none is configured
	 * @return the configured tagline, or the fallback
	 */
	public String bannerTaglineOr(String fallback) {
		return (this.bannerTagline != null && !this.bannerTagline.isBlank()) ? this.bannerTagline.trim() : fallback;
	}

	private static String orDefault(String value, String fallback) {
		return (value != null) ? value : fallback;
	}

}
