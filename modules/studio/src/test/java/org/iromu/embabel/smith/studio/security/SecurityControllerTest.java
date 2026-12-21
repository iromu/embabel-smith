/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.security;

import java.nio.file.Path;
import java.util.List;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.studio.rest.RestTestFixtures;
import org.iromu.embabel.smith.studio.source.SourceService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Offline tests for the Security pane: the static scan of a pack from a source. */
class SecurityControllerTest {

	@Test
	void scansPackAndReturnsVerdict(@TempDir Path tmp) {
		RestTestFixtures.writePack(tmp, RestTestFixtures.pack("summarizer", "summarize"));
		SecurityController controller = new SecurityController(
				new SourceService(new EmbabelSmithProperties(List.of("folder:" + tmp), null, null, null, null), ""));
		SecurityResponse response = controller.scan(new SecurityRequest("folder:" + tmp, "summarizer"));
		assertThat(response.error()).isNull();
		assertThat(response.scan().specName()).isEqualTo("summarizer");
		assertThat(response.scan().verdict()).isIn("SAFE", "REVIEW", "BLOCK");
		assertThat(response.scan().summary()).isNotBlank();
	}

	@Test
	void returnsErrorWhenNoSourceOrSpec() {
		SecurityController controller = new SecurityController(
				new SourceService(new EmbabelSmithProperties(null, null, null, null, null), ""));
		SecurityResponse response = controller.scan(new SecurityRequest("", ""));
		assertThat(response.error()).contains("No source or spec");
	}

	@Test
	void returnsErrorForUnknownSpec(@TempDir Path tmp) {
		SecurityController controller = new SecurityController(
				new SourceService(new EmbabelSmithProperties(List.of("folder:" + tmp), null, null, null, null), ""));
		SecurityResponse response = controller.scan(new SecurityRequest("folder:" + tmp, "nope"));
		assertThat(response.error()).contains("not found");
	}

}
