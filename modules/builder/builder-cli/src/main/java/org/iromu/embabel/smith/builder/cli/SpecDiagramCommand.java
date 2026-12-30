/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.cli;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;

import org.iromu.embabel.smith.builder.specdiagram.SpecDiagramRefresh;
import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;

/**
 * Renders one agent specification directory as a mermaid graph and refreshes its README.
 *
 * @author Ivan Rodriguez
 */
@Command(name = "diagram", description = "Renders an agent specification as a mermaid graph and refreshes its README")
public class SpecDiagramCommand implements Callable<Integer> {

	@Parameters(index = "0", paramLabel = "SPEC_DIR", description = "the agent specification directory")
	private Path specDir;

	@Override
	public Integer call() throws Exception {
		SpecDiagramRefresh refresh = new SpecDiagramRefresh();
		if (Files.exists(this.specDir.resolve("manifest.yml"))) {
			refresh.agentSpec(this.specDir);
		}
		else if (Files.exists(this.specDir.resolve("agents.yml"))) {
			refresh.multiAgentSpec(this.specDir);
		}
		else {
			System.err.println(
					"not a specification directory: " + this.specDir + " carries neither manifest.yml nor agents.yml");
			return 2;
		}
		System.out.println("README.md refreshed: " + this.specDir.resolve("README.md"));
		return 0;
	}

}
