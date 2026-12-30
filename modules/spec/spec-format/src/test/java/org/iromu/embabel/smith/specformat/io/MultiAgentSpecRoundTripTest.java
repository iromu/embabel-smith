/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.io;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Offline round-trip for a multi-agent specification: writing it produces one directory
 * per spec, and reading it back returns the same specs in the order the multi-agent-spec
 * runs.
 *
 * @author Ivan Rodriguez
 */
class MultiAgentSpecRoundTripTest {

	private final MultiAgentSpecWriter writer = new MultiAgentSpecWriter();

	private final MultiAgentSpecReader reader = new MultiAgentSpecReader();

	@Test
	void writesOneDirectoryPerSpecBesideTheSpecManifest(@TempDir Path dir) throws Exception {
		this.writer.write(multiAgentSpec("explainer_process", spec("research"), spec("write")), dir);

		assertThat(Files.isRegularFile(dir.resolve("agents.yml"))).isTrue();
		assertThat(Files.isRegularFile(dir.resolve("research/manifest.yml"))).isTrue();
		assertThat(Files.isRegularFile(dir.resolve("research/goal.yml"))).isTrue();
		assertThat(Files.isRegularFile(dir.resolve("research/steps/extractTopic.yml"))).isTrue();
		assertThat(Files.isRegularFile(dir.resolve("research/types/TopicBrief.yml"))).isTrue();
		assertThat(Files.isRegularFile(dir.resolve("write/manifest.yml"))).isTrue();
	}

	@Test
	void readsBackTheSameSpecs(@TempDir Path dir) throws Exception {
		MultiAgentSpec multiAgentSpec = multiAgentSpec("explainer_process", spec("research"), spec("write"));
		this.writer.write(multiAgentSpec, dir);

		assertThat(this.reader.read(dir)).isEqualTo(multiAgentSpec);
	}

	@Test
	void rewritesDroppingTheStaleAgentDirectories(@TempDir Path dir) throws Exception {
		this.writer.write(multiAgentSpec("trading", spec("alpha"), spec("beta")), dir);

		this.writer.write(multiAgentSpec("trading", spec("alpha")), dir);

		assertThat(this.reader.read(dir).agents()).extracting(AgentSpec::name).containsExactly("alpha");
	}

	@Test
	void readsTheSpecsBackInTheRunOrderNotTheDirectoryOrder(@TempDir Path dir) throws Exception {
		// "alpha" sorts before "zebra", so the directory listing and the run order
		// genuinely disagree: the manifest's order must win.
		MultiAgentSpec multiAgentSpec = multiAgentSpec("trading", spec("zebra"), spec("alpha"));
		this.writer.write(multiAgentSpec, dir);

		assertThat(this.reader.read(dir).agents()).extracting(AgentSpec::name).containsExactly("zebra", "alpha");
	}

	@Test
	void everyPublishedSpecIsIngestibleOnItsOwn(@TempDir Path dir) throws Exception {
		this.writer.write(multiAgentSpec("explainer_process", spec("research"), spec("write")), dir);

		// A source recognises a spec by the manifest.yml in its directory: every agent of
		// the spec qualifies, so the runtime can ingest the published multi-agent-spec
		// whole.
		try (var subdirs = Files.list(dir)) {
			assertThat(subdirs.filter(Files::isDirectory))
				.allMatch((d) -> Files.isRegularFile(d.resolve("manifest.yml")));
		}
	}

	@Test
	void writesUnnamedSpecsUnderPositionalDirectories(@TempDir Path dir) throws Exception {
		AgentSpec unnamed = new AgentSpec(new AgentSpecManifest("", "0.1.0"), SampleAgentSpecs.singleStep().goal(),
				SampleAgentSpecs.singleStep().steps(), SampleAgentSpecs.singleStep().types());

		Path written = this.writer.write(multiAgentSpec("nameless", unnamed, unnamed), dir);

		assertThat(written).isEqualTo(dir);
		assertThat(Files.isDirectory(dir.resolve("agent-0"))).isTrue();
		assertThat(Files.isDirectory(dir.resolve("agent-1"))).isTrue();
	}

	@Test
	void ignoresASubdirectoryThatIsNotASpec(@TempDir Path dir) throws Exception {
		this.writer.write(multiAgentSpec("explainer_process", spec("research")), dir);
		Files.createDirectories(dir.resolve("notes"));

		MultiAgentSpec read = this.reader.read(dir);

		assertThat(read.agents()).extracting(AgentSpec::name).containsExactly("research");
	}

	@Test
	void refusesAnAgentNameThatWouldEscapeTheSpecDirectory(@TempDir Path dir) {
		assertThatThrownBy(() -> this.writer.write(multiAgentSpec("trading", spec("../evil")), dir))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("../evil");
	}

	private static MultiAgentSpec multiAgentSpec(String name, AgentSpec... agents) {
		return new MultiAgentSpec(name, List.of(agents));
	}

	private static AgentSpec spec(String name) {
		AgentSpec sample = SampleAgentSpecs.explainer();
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"), sample.goal(), sample.steps(), sample.types());
	}

}
