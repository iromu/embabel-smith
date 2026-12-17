/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.runtime.theme;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EmbabelSmithThemeTest {

	@Test
	void thePaletteDefaultsToTheDeepSpacePaletteAndTheBannerStaysUnset() {
		var theme = EmbabelSmithTheme.deepSpace();
		assertThat(theme.primary()).isEqualTo(EmbabelSmithPalette.PRIMARY);
		assertThat(theme.accent()).isEqualTo(EmbabelSmithPalette.ACCENT);
		assertThat(theme.border()).isEqualTo(EmbabelSmithPalette.BORDER);
		assertThat(theme.page()).isEqualTo(EmbabelSmithPalette.PAGE);
		assertThat(theme.surface()).isEqualTo(EmbabelSmithPalette.SURFACE);
		assertThat(theme.ink()).isEqualTo(EmbabelSmithPalette.INK);
		assertThat(theme.inkMuted()).isEqualTo(EmbabelSmithPalette.INK_MUTED);
		assertThat(theme.success()).isEqualTo(EmbabelSmithPalette.SUCCESS);
		assertThat(theme.failure()).isEqualTo(EmbabelSmithPalette.FAILURE);
		assertThat(theme.bannerTitle()).isNull();
		assertThat(theme.bannerTagline()).isNull();
	}

	@Test
	void aConfiguredThemeKeepsItsPaletteAndBannerCopy() {
		var theme = new EmbabelSmithTheme("#ff0000", null, null, null, null, null, null, null, null, " The Forge ",
				"sparks fly");
		assertThat(theme.primary()).isEqualTo("#ff0000");
		assertThat(theme.accent()).isEqualTo(EmbabelSmithPalette.ACCENT);
		assertThat(theme.bannerTitleOr("fallback")).isEqualTo("The Forge");
		assertThat(theme.bannerTaglineOr("fallback")).isEqualTo("sparks fly");
	}

	@Test
	void blankAndMissingBannerKeysLeaveTheReaderOnTheFallback() {
		assertThat(EmbabelSmithTheme.deepSpace().bannerTitleOr("fallback")).isEqualTo("fallback");
		assertThat(EmbabelSmithTheme.deepSpace().bannerTaglineOr("fallback")).isEqualTo("fallback");
		var blank = new EmbabelSmithTheme(null, null, null, null, null, null, null, null, null, "  ", null);
		assertThat(blank.bannerTitleOr("fallback")).isEqualTo("fallback");
	}

}
