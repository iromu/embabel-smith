/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.io;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * BH-06 regression: the writer refuses an agent name that is not a single path segment,
 * or that two agents share, before it creates or writes anything, so stale cleanup can
 * never delete a destination directory this write did not name.
 *
 * @author Ivan Rodriguez
 */
class MultiAgentSpecWriterNameBoundaryTest {

	private final MultiAgentSpecWriter writer = new MultiAgentSpecWriter();

	private final MultiAgentSpecReader reader = new MultiAgentSpecReader();

	// The alias resolves inside the directory but under a different name than the raw
	// one recorded for cleanup, so the vulnerable writer deleted the pre-existing
	// victim/ directory after writing into it.
	@Test
	void refusesAnAliasedAgentNameAndLeavesTheDestinationUntouched(@TempDir Path dir) throws Exception {
		specShapedSentinel(dir.resolve("victim"));

		assertThatThrownBy(() -> this.writer.write(multiAgentSpec("trading", spec("x/../victim")), dir))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("x/../victim");

		assertThat(Files.readString(dir.resolve("victim/keep.txt"))).isEqualTo("keep");
		assertThat(Files.isRegularFile(dir.resolve("victim/manifest.yml"))).isTrue();
		assertThat(Files.notExists(dir.resolve("agents.yml"))).isTrue();
		assertThat(childrenOf(dir)).containsExactly("victim");
	}

	// A nested name used to throw mid-write, once agents.yml was already on disk;
	// refusing before the first mutation leaves nothing partial behind.
	@Test
	void refusesANestedAgentNameBeforeWritingAnything(@TempDir Path dir) throws Exception {
		specShapedSentinel(dir.resolve("victim"));

		assertThatThrownBy(() -> this.writer.write(multiAgentSpec("trading", spec("nested/agent")), dir))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("nested/agent");

		assertThat(Files.readString(dir.resolve("victim/keep.txt"))).isEqualTo("keep");
		assertThat(Files.notExists(dir.resolve("agents.yml"))).isTrue();
		assertThat(childrenOf(dir)).containsExactly("victim");
	}

	// Two specs sharing a name wrote over one another and the manifest listed the name
	// twice, so a read kept only one of them.
	@Test
	void refusesTwoAgentsThatShareADirectoryName(@TempDir Path dir) throws Exception {
		specShapedSentinel(dir.resolve("victim"));

		assertThatThrownBy(() -> this.writer.write(multiAgentSpec("trading", spec("dup"), spec("dup")), dir))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("dup");

		assertThat(Files.readString(dir.resolve("victim/keep.txt"))).isEqualTo("keep");
		assertThat(Files.notExists(dir.resolve("agents.yml"))).isTrue();
		assertThat(childrenOf(dir)).containsExactly("victim");
	}

	// The positional fallback name is a directory name like any other: a named spec
	// claiming it collides with the unnamed spec's fallback directory.
	@Test
	void refusesANamedSpecThatCollidesWithAFallbackDirectory(@TempDir Path dir) throws Exception {
		assertThatThrownBy(() -> this.writer.write(multiAgentSpec("trading", unnamed(), spec("agent-0")), dir))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("agent-0");

		assertThat(Files.notExists(dir.resolve("agents.yml"))).isTrue();
		assertThat(childrenOf(dir)).isEmpty();
	}

	// An unnamed or whitespace-only name keeps its documented positional directory, and
	// a plain directory that is not agent-shaped is none of the writer's to delete.
	@Test
	void unnamedAndWhitespaceNamesKeepTheirPositionalDirectories(@TempDir Path dir) throws Exception {
		Files.createDirectories(dir.resolve("notes"));
		Files.writeString(dir.resolve("notes/readme.txt"), "not a spec");

		this.writer.write(multiAgentSpec("nameless", spec(""), spec("   ")), dir);

		assertThat(Files.isDirectory(dir.resolve("agent-0"))).isTrue();
		assertThat(Files.isDirectory(dir.resolve("agent-1"))).isTrue();
		assertThat(Files.readString(dir.resolve("notes/readme.txt"))).isEqualTo("not a spec");
	}

	@Test
	void roundTripsAcceptedNamesExactly(@TempDir Path dir) throws Exception {
		MultiAgentSpec multiAgentSpec = multiAgentSpec("trading", spec("research"), spec("write"), spec("my.agent-1"));

		this.writer.write(multiAgentSpec, dir);

		assertThat(this.reader.read(dir)).isEqualTo(multiAgentSpec);
	}

	// The positional directories carry the specs the manifest cannot name, and the read
	// still returns them in run order.
	@Test
	void roundTripsUnnamedSpecsThroughThePositionalDirectories(@TempDir Path dir) throws Exception {
		MultiAgentSpec multiAgentSpec = multiAgentSpec("nameless", spec(""), spec("   "));

		this.writer.write(multiAgentSpec, dir);

		assertThat(this.reader.read(dir)).isEqualTo(multiAgentSpec);
	}

	// A directory the reader would treat as an agent spec: what stale cleanup deletes
	// when it is not among the names this write produced.
	private static void specShapedSentinel(Path dir) throws Exception {
		Files.createDirectories(dir);
		Files.writeString(dir.resolve("manifest.yml"), "name: victim\nversion: 1.0.0\n");
		Files.writeString(dir.resolve("keep.txt"), "keep");
	}

	private static List<String> childrenOf(Path dir) throws Exception {
		try (Stream<Path> children = Files.list(dir)) {
			return children.map((child) -> child.getFileName().toString()).sorted().toList();
		}
	}

	private static AgentSpec unnamed() {
		AgentSpec sample = SampleAgentSpecs.singleStep();
		return new AgentSpec(new AgentSpecManifest("", "0.1.0"), sample.goal(), sample.steps(), sample.types());
	}

	private static MultiAgentSpec multiAgentSpec(String name, AgentSpec... agents) {
		return new MultiAgentSpec(name, List.of(agents));
	}

	private static AgentSpec spec(String name) {
		AgentSpec sample = SampleAgentSpecs.explainer();
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"), sample.goal(), sample.steps(), sample.types());
	}

}
