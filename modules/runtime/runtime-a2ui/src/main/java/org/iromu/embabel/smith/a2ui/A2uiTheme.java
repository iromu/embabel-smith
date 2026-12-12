/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.a2ui;

import org.iromu.embabel.smith.runtime.theme.SmithPalette;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The surface's theme: its palette and welcome banner, each key defaulting to the
 * deep-space palette.
 *
 * @author Ivan Rodriguez
 */
@ConfigurationProperties(prefix = "embabel-smith.a2ui.theme")
record A2uiTheme(String primary, String accent, String border, String page, String surface, String ink, String inkMuted,
		String success, String failure, String bannerTitle, String bannerTagline) {

	public A2uiTheme {
		primary = orDefault(primary, SmithPalette.PRIMARY);
		accent = orDefault(accent, SmithPalette.ACCENT);
		border = orDefault(border, SmithPalette.BORDER);
		page = orDefault(page, SmithPalette.PAGE);
		surface = orDefault(surface, SmithPalette.SURFACE);
		ink = orDefault(ink, SmithPalette.INK);
		inkMuted = orDefault(inkMuted, SmithPalette.INK_MUTED);
		success = orDefault(success, SmithPalette.SUCCESS);
		failure = orDefault(failure, SmithPalette.FAILURE);
		bannerTitle = orDefault(bannerTitle, "Embabel Smith — A2UI surface");
		bannerTagline = orDefault(bannerTagline, "the agent-spec engine, in the browser");
	}

	private static String orDefault(String value, String fallback) {
		return (value != null) ? value : fallback;
	}

}
