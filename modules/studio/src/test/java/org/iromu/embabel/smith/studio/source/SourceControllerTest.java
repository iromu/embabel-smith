/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.studio.source;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.iromu.embabel.smith.studio.rest.RestTestFixtures;

import org.iromu.embabel.smith.builder.lifecycle.LifecycleMetadata;
import org.iromu.embabel.smith.builder.lifecycle.LifecycleState;
import org.iromu.embabel.smith.builder.lifecycle.SpecContentHash;
import org.iromu.embabel.smith.runtime.core.EmbabelSmithProperties;
import org.iromu.embabel.smith.specformat.io.Yaml;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Offline tests for the sources surface: the configured source and the specs' lifecycle +
 * drift.
 */
class SourceControllerTest {

	@Test
	void listsTheConfiguredSourceWithKind() {
		SourceService sourceService = new SourceService(
				new EmbabelSmithProperties(List.of("folder:/a"), null, null, null, null), "");
		SourceController controller = new SourceController(sourceService);
		assertThat(controller.sources()).containsExactly(new SourceInfo("folder:/a", "folder"));
	}

	@Test
	void listsNoSourcesWhenUnconfigured() {
		SourceController controller = new SourceController(
				new SourceService(new EmbabelSmithProperties(null, null, null, null, null), ""));
		assertThat(controller.sources()).isEmpty();
	}

	@Test
	void listsSpecsWithLifecycleAndNoDrift(@TempDir Path tmp) throws Exception {
		AgentSpec active = RestTestFixtures.spec("active", "s1");
		RestTestFixtures.writeSpec(tmp, active);
		// The sidecar records the spec's semantic content hash (what the builder stamps);
		// a matching
		// hash means no drift, so the spec must not be reported as drifted.
		writeSidecar(tmp.resolve("active"), SpecContentHash.of(active), LifecycleState.ACTIVE, 1.0);
		RestTestFixtures.writeSpec(tmp, RestTestFixtures.spec("plain", "s1"));

		SourceController controller = new SourceController(
				new SourceService(new EmbabelSmithProperties(List.of("folder:" + tmp), null, null, null, null), ""));
		List<SpecInfo> specs = controller.specs("folder:" + tmp);
		assertThat(specs).hasSize(2);

		SpecInfo activeInfo = specs.stream().filter(p -> p.name().equals("active")).findFirst().orElseThrow();
		assertThat(activeInfo.lifecycleState()).isEqualTo("ACTIVE");
		assertThat(activeInfo.baselinePassRate()).isEqualTo(1.0);
		assertThat(activeInfo.drift()).isFalse();

		SpecInfo plainInfo = specs.stream().filter(p -> p.name().equals("plain")).findFirst().orElseThrow();
		assertThat(plainInfo.lifecycleState()).isNull();
		assertThat(plainInfo.baselinePassRate()).isNull();
		assertThat(plainInfo.drift()).isFalse();
	}

	@Test
	void reportsDriftWhenContentHashMovedFromSidecar(@TempDir Path tmp) throws Exception {
		RestTestFixtures.writeSpec(tmp, RestTestFixtures.spec("drifted", "s1"));
		writeSidecar(tmp.resolve("drifted"), "a-stale-hash", LifecycleState.ACTIVE, 0.5);

		SourceController controller = new SourceController(
				new SourceService(new EmbabelSmithProperties(List.of("folder:" + tmp), null, null, null, null), ""));
		List<SpecInfo> specs = controller.specs("folder:" + tmp);
		assertThat(specs).hasSize(1);
		assertThat(specs.get(0).drift()).isTrue();
		assertThat(specs.get(0).lifecycleState()).isEqualTo("ACTIVE");
	}

	@Test
	void listsGoalsExportedBySpecs(@TempDir Path tmp) {
		RestTestFixtures.writeSpec(tmp, RestTestFixtures.spec("alpha", "s1"));
		RestTestFixtures.writeSpec(tmp, RestTestFixtures.spec("beta", "s1"));

		SourceController controller = new SourceController(
				new SourceService(new EmbabelSmithProperties(List.of("folder:" + tmp), null, null, null, null), ""));
		// Each spec exports the goal named in its goal spec; the Run pane runs a goal,
		// not a spec.
		assertThat(controller.goals("folder:" + tmp)).containsExactlyInAnyOrder("alpha", "beta");
	}

	private static void writeSidecar(Path specDir, String hash, LifecycleState state, double baseline)
			throws Exception {
		LifecycleMetadata metadata = new LifecycleMetadata(hash, baseline, state, "2026-01-01T00:00:00Z");
		Files.writeString(specDir.resolve("lifecycle.yml"), Yaml.mapper().writeValueAsString(metadata));
	}

}
