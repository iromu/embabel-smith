/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.lifecycle;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import org.iromu.embabel.smith.specformat.io.Yaml;
import org.iromu.embabel.smith.specformat.model.AgentSpec;

/**
 * Stamps the lifecycle sidecar of a published spec: content hash, baseline pass-rate,
 * initial state. The builder always records {@link LifecycleState#INCUBATING}; promoting
 * to {@code active} is a later transition owned by the studio, not by the builder.
 *
 * @author Ivan Rodriguez
 */
public class LifecycleStamper {

	/**
	 * Stamps a spec at its recorded baseline pass-rate, which does not drive the initial
	 * state.
	 * @param spec the agent spec whose content hash is stamped.
	 * @param baselinePassRate the eval pass-rate recorded at baseline.
	 * @return the lifecycle metadata with the initial state.
	 */
	public LifecycleMetadata stamp(AgentSpec spec, double baselinePassRate) {
		return stamp(SpecContentHash.of(spec), baselinePassRate);
	}

	/**
	 * Computes the lifecycle metadata from a pre-computed content hash, for an artifact
	 * whose load-bearing surface is not an {@link AgentSpec} — the skill target hashes
	 * its {@code SKILL.md} and {@code evals.json}.
	 * @param contentHash the deterministic hash of the artifact's load-bearing surface.
	 * @param baselinePassRate the eval pass-rate recorded at baseline.
	 * @return the lifecycle metadata with the initial state.
	 */
	public LifecycleMetadata stamp(String contentHash, double baselinePassRate) {
		return new LifecycleMetadata(contentHash, baselinePassRate, LifecycleState.INCUBATING,
				Instant.now().toString());
	}

	/**
	 * Writes the {@code lifecycle.yml} sidecar into the spec directory.
	 * @param specDir the spec directory the sidecar is written into.
	 * @param metadata the lifecycle metadata to serialize.
	 */
	public void write(Path specDir, LifecycleMetadata metadata) throws IOException {
		String yaml = Yaml.mapper().writerWithDefaultPrettyPrinter().writeValueAsString(metadata);
		Files.writeString(specDir.resolve("lifecycle.yml"), yaml);
	}

}
