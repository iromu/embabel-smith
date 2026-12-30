/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.io;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecEntry;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpecManifest;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.DatabindException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The {@code agents} list of a multi-agent specification accepts either form: a bare name
 * — the member spec's manifest name — or an entry object carrying the member's provenance
 * ({@code computedHash}, {@code version}, {@code createdAt}, {@code updatedAt}). An entry
 * carrying nothing but its name writes back as the bare name, so the list's existing
 * shape is untouched.
 *
 * @author Ivan Rodriguez
 */
class MultiAgentSpecAgentsListTest {

	private final MultiAgentSpecWriter writer = new MultiAgentSpecWriter();

	private final MultiAgentSpecReader reader = new MultiAgentSpecReader();

	private final AgentSpecWriter specWriter = new AgentSpecWriter();

	@Test
	void readsBareNamesAsNameOnlyEntries(@TempDir Path dir) throws Exception {
		memberAt(dir, "alpha");
		memberAt(dir, "beta");
		Files.writeString(dir.resolve("agents.yml"), """
				process: trading
				version: 1.0.0
				agents:
				  - alpha
				  - beta
				""");

		MultiAgentSpec read = this.reader.read(dir);

		assertThat(read.manifest().agents()).containsExactly(AgentSpecEntry.of("alpha"), AgentSpecEntry.of("beta"));
		assertThat(read.agents()).extracting(AgentSpec::name).containsExactly("alpha", "beta");
	}

	@Test
	void readsEntryObjectsCarryingProvenance(@TempDir Path dir) throws Exception {
		memberAt(dir, "alpha");
		memberAt(dir, "beta");
		Files.writeString(dir.resolve("agents.yml"), """
				process: trading
				version: 1.0.0
				agents:
				  - name: beta
				    computedHash: hash-b
				    version: 2.0.0
				    createdAt: 2026-11-01
				    updatedAt: 2026-12-30
				  - name: alpha
				""");

		MultiAgentSpec read = this.reader.read(dir);

		assertThat(read.manifest().agents().get(0))
			.isEqualTo(new AgentSpecEntry("beta", "hash-b", "2.0.0", "2026-11-01", "2026-12-30"));
		assertThat(read.manifest().agents().get(1)).isEqualTo(AgentSpecEntry.of("alpha"));
		assertThat(read.agents()).extracting(AgentSpec::name).containsExactly("beta", "alpha");
	}

	@Test
	void roundTripsProvenanceThroughTheManifest(@TempDir Path dir) throws Exception {
		MultiAgentSpec multiAgentSpec = new MultiAgentSpec(new MultiAgentSpecManifest("trading", "1.0.0", List
			.of(new AgentSpecEntry("alpha", "hash-a", "1.2.0", "2026-12-01", "2026-12-30"), AgentSpecEntry.of("beta"))),
				List.of(spec("alpha"), spec("beta")));

		this.writer.write(multiAgentSpec, dir);

		assertThat(Files.readString(dir.resolve("agents.yml"))).contains("computedHash:");
		assertThat(this.reader.read(dir).manifest().agents()).isEqualTo(multiAgentSpec.manifest().agents());
	}

	@Test
	void writesNameOnlyEntriesAsBareNames(@TempDir Path dir) throws Exception {
		this.writer.write(new MultiAgentSpec("trading", List.of(spec("alpha"))), dir);

		assertThat(Files.readString(dir.resolve("agents.yml"))).doesNotContain("name:");
	}

	@Test
	void refusesAnEntryObjectWithAnUnknownKey(@TempDir Path dir) throws Exception {
		memberAt(dir, "alpha");
		Files.writeString(dir.resolve("agents.yml"), """
				process: trading
				version: 1.0.0
				agents:
				  - name: alpha
				    author: someone
				""");

		assertThatThrownBy(() -> this.reader.read(dir)).isInstanceOf(DatabindException.class);
	}

	@Test
	void refusesAnEntryThatIsNeitherANameNorAnObject(@TempDir Path dir) throws Exception {
		memberAt(dir, "alpha");
		Files.writeString(dir.resolve("agents.yml"), """
				process: trading
				version: 1.0.0
				agents:
				  - 42
				""");

		assertThatThrownBy(() -> this.reader.read(dir)).isInstanceOf(DatabindException.class);
	}

	private void memberAt(Path dir, String name) throws Exception {
		this.specWriter.write(spec(name), dir.resolve(name));
	}

	private static AgentSpec spec(String name) {
		AgentSpec sample = SampleAgentSpecs.explainer();
		return new AgentSpec(new AgentSpecManifest(name, "1.0.0"), sample.goal(), sample.steps(), sample.types());
	}

}
