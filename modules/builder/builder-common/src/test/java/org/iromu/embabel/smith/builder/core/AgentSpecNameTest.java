/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.core;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests of {@link AgentSpecName#slug}: deterministic (same description → same
 * slug), non-alphanumerics collapse to '-', slugs are truncated to 40 chars, and
 * empty/null fall back to {@code built-spec}.
 */
class AgentSpecNameTest {

	@Test
	void sameDescriptionYieldsTheSameSlug() {
		String description = "Explain Coffee Machines to a Beginner";
		assertThat(AgentSpecName.slug(description)).isEqualTo(AgentSpecName.slug(description));
	}

	@Test
	void nonAlphanumericsBecomeDashes() {
		assertThat(AgentSpecName.slug("Hello, World! (v2)")).isEqualTo("hello-world-v2");
	}

	@Test
	void longDescriptionsAreTruncatedToFortyChars() {
		String slug = AgentSpecName.slug("a".repeat(50));
		assertThat(slug).hasSize(40);
		assertThat(slug).isEqualTo("a".repeat(40));
	}

	@Test
	void emptyOrNullFallsBackToBuiltSpec() {
		assertThat(AgentSpecName.slug("")).isEqualTo("built-spec");
		assertThat(AgentSpecName.slug("   ")).isEqualTo("built-spec");
		assertThat(AgentSpecName.slug(null)).isEqualTo("built-spec");
	}

}
