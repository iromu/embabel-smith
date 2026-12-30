/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.cli;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.iromu.embabel.smith.specformat.io.AgentSpecWriter;
import org.iromu.embabel.smith.specformat.io.MultiAgentSpecWriter;
import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The diagram command reads a written spec directory and refreshes its README.
 *
 * @author Ivan Rodriguez
 */
class SpecDiagramCommandTest {

	@TempDir
	Path tmp;

	@Test
	void theCommandRefreshesTheReadmeOfAWrittenSpecDirectory() throws Exception {
		Path specDir = this.tmp.resolve("trivial");
		new AgentSpecWriter().write(SampleAgentSpecs.singleStep(), specDir);

		int exit = new CommandLine(new SpecDiagramCommand()).execute(specDir.toString());

		assertThat(exit).isEqualTo(0);
		String readme = Files.readString(specDir.resolve("README.md"));
		assertThat(readme).contains("<!-- spec-diagram:start -->").contains("flowchart LR");
		assertThat(readme).contains("agent_trivial(\"trivial\")");
	}

	@Test
	void theCommandDrawsAMultiAgentSpecAndGainsAReadmePerAgentDirectory() throws Exception {
		AgentSpec extractor = new AgentSpec(new AgentSpecManifest("extractor", "1.0.0", "GOAP", null),
				new GoalStepSpec("goal", "extracted", "The topic is extracted", "TopicBrief", false),
				List.of(ActionStepSpec.action("extractTopic", "Extract", List.of(SampleAgentSpecs.USER_INPUT),
						"TopicBrief", "prompt")),
				List.of());
		AgentSpec writer = new AgentSpec(new AgentSpecManifest("writer", "1.0.0", "GOAP", null),
				GoalStepSpec.exportedGoal("explainerDone", "The explainer is done",
						SampleAgentSpecs.BACKGROUND_MESSAGE),
				List.of(ActionStepSpec.action("writeExplainer", "Write", List.of("TopicBrief"),
						SampleAgentSpecs.BACKGROUND_MESSAGE, "prompt")),
				List.of());
		Path specDir = this.tmp.resolve("pipeline");
		new MultiAgentSpecWriter().write(new MultiAgentSpec("pipeline", List.of(extractor, writer)), specDir);

		int exit = new CommandLine(new SpecDiagramCommand()).execute(specDir.toString());

		assertThat(exit).isEqualTo(0);
		assertThat(Files.readString(specDir.resolve("README.md"))).contains("<!-- spec-diagram:start -->")
			.contains("agent_extractor(\"extractor\")")
			.contains("type_TopicBrief --> step_writer_writeExplainer");
		assertThat(Files.readString(specDir.resolve("extractor").resolve("README.md")))
			.as("each agent directory draws its own graph, not the merged one")
			.contains("step_extractTopic(\"extractTopic\")")
			.doesNotContain("step_extractor_extractTopic");
		assertThat(Files.readString(specDir.resolve("writer").resolve("README.md")))
			.contains("agent_writer(\"writer\")")
			.contains("step_writeExplainer(\"writeExplainer\")");
	}

	@Test
	void aDirectoryThatIsNotASpecDirectoryFailsTheCommand() {
		int exit = new CommandLine(new SpecDiagramCommand()).execute(this.tmp.toString());

		assertThat(exit).isNotEqualTo(0);
	}

}
