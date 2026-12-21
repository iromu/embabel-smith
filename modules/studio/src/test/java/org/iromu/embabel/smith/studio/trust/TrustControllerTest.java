/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.trust;

import java.nio.file.Path;
import java.util.List;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.studio.rest.RestTestFixtures;
import org.iromu.embabel.smith.studio.source.SourceService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Offline tests for the Trust pane: a pack's tool groups against a tier allowlist. */
class TrustControllerTest {

	@Test
	void allowsPackWithNoToolGroupsUnderStandard(@TempDir Path tmp) {
		RestTestFixtures.writePack(tmp, RestTestFixtures.pack("summarizer", "summarize"));
		TrustController controller = new TrustController(
				new SourceService(new EmbabelSmithProperties(List.of("folder:" + tmp), null, null, null, null), ""));
		TrustResponse response = controller.check(new TrustRequest("folder:" + tmp, "summarizer", "STANDARD"));
		assertThat(response.error()).isNull();
		assertThat(response.allowed()).isTrue();
		assertThat(response.disallowedGroups()).isEmpty();
		assertThat(response.tier()).isEqualTo("STANDARD");
	}

	@Test
	void deniesShellToolGroupUnderStandard(@TempDir Path tmp) {
		RestTestFixtures.writePack(tmp, RestTestFixtures.packWithToolGroup("shell-run", "run", "shell"));
		TrustController controller = new TrustController(
				new SourceService(new EmbabelSmithProperties(List.of("folder:" + tmp), null, null, null, null), ""));
		TrustResponse response = controller.check(new TrustRequest("folder:" + tmp, "shell-run", "STANDARD"));
		assertThat(response.allowed()).isFalse();
		assertThat(response.disallowedGroups()).contains("shell");
		assertThat(response.declaredToolGroups()).contains("shell");
	}

	@Test
	void allowsShellToolGroupUnderHigh(@TempDir Path tmp) {
		RestTestFixtures.writePack(tmp, RestTestFixtures.packWithToolGroup("shell-run", "run", "shell"));
		TrustController controller = new TrustController(
				new SourceService(new EmbabelSmithProperties(List.of("folder:" + tmp), null, null, null, null), ""));
		TrustResponse response = controller.check(new TrustRequest("folder:" + tmp, "shell-run", "HIGH"));
		assertThat(response.allowed()).isTrue();
	}

	@Test
	void defaultsToHighTierWhenUnspecified(@TempDir Path tmp) {
		RestTestFixtures.writePack(tmp, RestTestFixtures.packWithToolGroup("shell-run", "run", "shell"));
		TrustController controller = new TrustController(
				new SourceService(new EmbabelSmithProperties(List.of("folder:" + tmp), null, null, null, null), ""));
		TrustResponse response = controller.check(new TrustRequest("folder:" + tmp, "shell-run", null));
		assertThat(response.tier()).isEqualTo("HIGH");
		assertThat(response.allowed()).isTrue();
	}

	@Test
	void returnsErrorWhenNoSourceOrSpec() {
		TrustController controller = new TrustController(
				new SourceService(new EmbabelSmithProperties(null, null, null, null, null), ""));
		TrustResponse response = controller.check(new TrustRequest("", "", "STANDARD"));
		assertThat(response.error()).contains("No source or spec");
	}

}
