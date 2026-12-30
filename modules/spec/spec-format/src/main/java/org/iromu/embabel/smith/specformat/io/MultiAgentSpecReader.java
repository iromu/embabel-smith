/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.specformat.io;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecEntry;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpecManifest;
import tools.jackson.databind.ObjectMapper;

/**
 * Reads a multi-agent specification directory into an in-memory {@link MultiAgentSpec}.
 *
 * @author Ivan Rodriguez
 */
public class MultiAgentSpecReader {

	private final ObjectMapper yaml = Yaml.mapper();

	private final AgentSpecReader specReader = new AgentSpecReader();

	/**
	 * Reads the multi-agent-spec written under {@code dir}.
	 * @param dir the multi-agent-spec directory
	 * @return the multi-agent-spec, its agents in run order
	 */
	public MultiAgentSpec read(Path dir) throws IOException {
		MultiAgentSpecManifest manifest = this.yaml.readValue(Files.readString(dir.resolve("agents.yml")),
				MultiAgentSpecManifest.class);

		Map<String, AgentSpec> byName = new LinkedHashMap<>();
		for (Path specDir : specDirectories(dir)) {
			AgentSpec spec = this.specReader.read(specDir);
			byName.put(spec.name(), spec);
		}

		List<AgentSpec> ordered = new ArrayList<>();
		for (AgentSpecEntry entry : manifest.agents()) {
			AgentSpec spec = byName.remove(entry.name());
			if (spec != null) {
				ordered.add(spec);
			}
		}
		// A spec on disk that the manifest does not list is still part of the
		// multi-agent-spec;
		// appending it keeps the read lossless rather than silently dropping an agent.
		ordered.addAll(byName.values());
		return new MultiAgentSpec(manifest, ordered);
	}

	private List<Path> specDirectories(Path dir) throws IOException {
		try (Stream<Path> stream = Files.list(dir)) {
			return stream.filter(Files::isDirectory)
				.filter((candidate) -> Files.isRegularFile(candidate.resolve("manifest.yml")))
				.sorted(Comparator.comparing(Path::toString))
				.toList();
		}
	}

}
