/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.lifecycle;

import java.nio.file.Files;
import java.nio.file.Path;

import org.iromu.embabel.smith.specformat.io.Yaml;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class LifecycleStamperTest {

	private final LifecycleStamper stamper = new LifecycleStamper();

	@Test
	void stampsTheBaselineMetadata() {
		AgentSpec pack = SampleAgentSpecs.explainer();

		LifecycleMetadata metadata = stamper.stamp(pack, 1.0);

		assertThat(metadata.contentHash()).isEqualTo(SpecContentHash.of(pack));
		assertThat(metadata.baselinePassRate()).isEqualTo(1.0);
		assertThat(metadata.state()).isEqualTo(LifecycleState.INCUBATING); // builder
																			// always
																			// records the
																			// initial
																			// state
		assertThat(metadata.updatedAt()).isNotBlank();
	}

	@Test
	void aWeakBaselineStaysIncubating() {
		LifecycleMetadata metadata = stamper.stamp(SampleAgentSpecs.explainer(), 0.5);
		assertThat(metadata.state()).isEqualTo(LifecycleState.INCUBATING);
	}

	@Test
	void writesTheSidecarWithTheRecordedContent(@TempDir Path dir) throws Exception {
		AgentSpec pack = SampleAgentSpecs.explainer();
		LifecycleMetadata metadata = stamper.stamp(pack, 1.0);

		stamper.write(dir, metadata);

		String yaml = Files.readString(dir.resolve("lifecycle.yml"));
		assertThat(yaml).contains(metadata.contentHash());
		assertThat(yaml).contains("INCUBATING");

		LifecycleMetadata read = Yaml.mapper().readValue(yaml, LifecycleMetadata.class);
		assertThat(read.contentHash()).isEqualTo(metadata.contentHash());
		assertThat(read.baselinePassRate()).isEqualTo(1.0);
		assertThat(read.state()).isEqualTo(LifecycleState.INCUBATING);
	}

}
