/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.tui;

import org.iromu.embabel.smith.runtime.theme.SmithPalette;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The surface's theme: its palette and welcome banner, each key defaulting to the
 * deep-space palette.
 *
 * @author Ivan Rodriguez
 */
@ConfigurationProperties(prefix = "embabel-smith.tui.theme")
record TuiTheme(String primary, String accent, String border, String page, String surface, String ink, String inkMuted,
		String success, String failure, String bannerTitle, String bannerTagline) {

	public TuiTheme {
		primary = orDefault(primary, SmithPalette.PRIMARY);
		accent = orDefault(accent, SmithPalette.ACCENT);
		border = orDefault(border, SmithPalette.BORDER);
		page = orDefault(page, SmithPalette.PAGE);
		surface = orDefault(surface, SmithPalette.SURFACE);
		ink = orDefault(ink, SmithPalette.INK);
		inkMuted = orDefault(inkMuted, SmithPalette.INK_MUTED);
		success = orDefault(success, SmithPalette.SUCCESS);
		failure = orDefault(failure, SmithPalette.FAILURE);
		bannerTitle = orDefault(bannerTitle, "Embabel Smith");
		bannerTagline = orDefault(bannerTagline, "the agent-spec engine, from the terminal");
	}

	static TuiTheme deepSpace() {
		return new TuiTheme(null, null, null, null, null, null, null, null, null, null, null);
	}

	private static String orDefault(String value, String fallback) {
		return (value != null) ? value : fallback;
	}

}
