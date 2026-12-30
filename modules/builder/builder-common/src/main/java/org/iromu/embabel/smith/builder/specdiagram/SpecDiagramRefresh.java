/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.specdiagram;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.io.MultiAgentSpecReader;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;

/**
 * Refreshes the diagram READMEs of a specification directory on disk: one agent
 * specification gets its own graph, and a multi-agent specification the merged process
 * graph at the top plus each agent directory's own graph — an agent README is created
 * when its directory has none, so a composed process gains a README per agent without
 * anyone writing one by hand.
 *
 * @author Ivan Rodriguez
 */
public class SpecDiagramRefresh {

	private final SpecDiagramRenderer renderer = new SpecDiagramRenderer();

	/**
	 * Refreshes the single agent specification written under {@code specDir}.
	 * @param specDir the specification directory
	 * @throws IOException if the specification could not be read or a README written
	 */
	public void agentSpec(Path specDir) throws IOException {
		AgentSpec spec = new AgentSpecReader().read(specDir);
		SpecDiagramReadme.refreshOrCreate(specDir, spec.name(), this.renderer.render(spec));
	}

	/**
	 * Refreshes the multi-agent specification written under {@code specDir}: the merged
	 * graph in the directory's own README and each agent directory's own graph.
	 * @param specDir the multi-agent-spec directory
	 * @throws IOException if the specification could not be read or a README written
	 */
	public void multiAgentSpec(Path specDir) throws IOException {
		MultiAgentSpec multi = new MultiAgentSpecReader().read(specDir);
		SpecDiagramReadme.refreshOrCreate(specDir, multi.process(), this.renderer.renderMultiAgent(multi));
		for (Path agentDir : agentDirectories(specDir)) {
			AgentSpec agent = new AgentSpecReader().read(agentDir);
			SpecDiagramReadme.refreshOrCreate(agentDir, agent.name(), this.renderer.render(agent));
		}
	}

	// The reader's and the writer's own discovery rule: a subdirectory carrying a
	// manifest.yml is an agent of the multi-agent-spec.
	private static List<Path> agentDirectories(Path dir) throws IOException {
		try (var stream = Files.list(dir)) {
			return stream.filter(Files::isDirectory)
				.filter((candidate) -> Files.isRegularFile(candidate.resolve("manifest.yml")))
				.sorted(Comparator.comparing(Path::toString))
				.toList();
		}
	}

}
