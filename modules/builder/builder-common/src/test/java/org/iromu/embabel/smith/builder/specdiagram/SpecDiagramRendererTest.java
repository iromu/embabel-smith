/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.specdiagram;

import java.util.List;

import org.iromu.embabel.smith.specformat.model.ActionStepSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.iromu.embabel.smith.specformat.model.AgentSpecManifest;
import org.iromu.embabel.smith.specformat.model.DynamicTypeDef;
import org.iromu.embabel.smith.specformat.model.GoalStepSpec;
import org.iromu.embabel.smith.specformat.model.MultiAgentSpec;
import org.iromu.embabel.smith.specformat.samples.SampleAgentSpecs;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The renderer through the GraalJS engine the product ships — a diagram the builder draws
 * is a diagram the runtime would draw.
 *
 * @author Ivan Rodriguez
 */
class SpecDiagramRendererTest {

	@Test
	void theTwoStepExplainerComesOutAsTheStudiosGraphShape() throws Exception {
		String mermaid = new SpecDiagramRenderer().render(SampleAgentSpecs.explainer());

		assertThat(mermaid).startsWith("flowchart LR");
		assertThat(mermaid).contains("agent_explainer(\"explainer\")");
		assertThat(mermaid).contains("step_extractTopic(\"extractTopic\")");
		assertThat(mermaid).contains("step_writeExplainer(\"writeExplainer\")");
		assertThat(mermaid).contains("type_TopicBrief(\"TopicBrief\")");
		assertThat(mermaid).as("a framework type a step reads and no step produces is an entry")
			.contains("entry_com_embabel_agent_domain_io_UserInput(\"UserInput\")");
		assertThat(mermaid).as("a framework type a step produces stays a type node")
			.contains("type_com_embabel_agent_spec_model_BackgroundMessage");
		assertThat(mermaid).contains("goal_explainerComplete(\"explainerComplete\")");
		assertThat(mermaid).contains("agent_explainer -.-> step_extractTopic");
		assertThat(mermaid).contains("entry_com_embabel_agent_domain_io_UserInput --> step_extractTopic");
		assertThat(mermaid).contains("step_extractTopic --> type_TopicBrief");
		assertThat(mermaid).contains("type_TopicBrief --> step_writeExplainer");
		assertThat(mermaid).contains("type_com_embabel_agent_spec_model_BackgroundMessage --> goal_explainerComplete");
	}

	@Test
	void theKindHuesArriveAsClassDefsAndLinkStyles() throws Exception {
		String mermaid = new SpecDiagramRenderer().render(SampleAgentSpecs.explainer());

		assertThat(mermaid).contains("classDef agent fill:#2b233d,stroke:#b493ff,color:#e8edf6");
		assertThat(mermaid).contains("classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6");
		assertThat(mermaid).contains("classDef type fill:#3d2a18,stroke:#ffb066,color:#e8edf6");
		assertThat(mermaid).contains("classDef entry fill:#153236,stroke:#58cfe0,color:#e8edf6");
		assertThat(mermaid).contains("classDef goal fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6");
		assertThat(mermaid).as("an unused kind draws no classDef").doesNotContain("classDef skill");
		assertThat(mermaid).contains("linkStyle 0 stroke:#b493ff");
	}

	@Test
	void theMultiAgentGraphSharesTheHandoffTypeAcrossItsAgents() throws Exception {
		AgentSpec extractor = new AgentSpec(new AgentSpecManifest("extractor", "1.0.0", "GOAP", null),
				new GoalStepSpec("goal", "extracted", "The topic is extracted", "TopicBrief", false),
				List.of(ActionStepSpec.action("extractTopic", "Extract", List.of(SampleAgentSpecs.USER_INPUT),
						"TopicBrief", "prompt")),
				List.of(new DynamicTypeDef("TopicBrief", "The extracted topic", List.of(), List.of(), false)));
		AgentSpec writer = new AgentSpec(new AgentSpecManifest("writer", "1.0.0", "GOAP", null),
				GoalStepSpec.exportedGoal("explainerDone", "The explainer is done",
						SampleAgentSpecs.BACKGROUND_MESSAGE),
				List.of(ActionStepSpec.action("writeExplainer", "Write", List.of("TopicBrief"),
						SampleAgentSpecs.BACKGROUND_MESSAGE, "prompt")),
				List.of());
		MultiAgentSpec multi = new MultiAgentSpec("pipeline", List.of(extractor, writer));

		String mermaid = new SpecDiagramRenderer().renderMultiAgent(multi);

		assertThat(mermaid).startsWith("flowchart LR");
		assertThat(mermaid).contains("agent_extractor(\"extractor\")").contains("agent_writer(\"writer\")");
		assertThat(mermaid).contains("step_extractor_extractTopic(\"extractTopic\")");
		assertThat(mermaid).contains("step_writer_writeExplainer(\"writeExplainer\")");
		assertThat(mermaid).as("the hand-off type is one node fed by one member and read by the other")
			.contains("step_extractor_extractTopic --> type_TopicBrief")
			.contains("type_TopicBrief --> step_writer_writeExplainer");
		assertThat(mermaid).contains("entry_com_embabel_agent_domain_io_UserInput(\"UserInput\")");
		assertThat(mermaid).contains("type_com_embabel_agent_spec_model_BackgroundMessage --> goal_explainerDone");
		assertThat(mermaid).as("the first member's goal keeps its own node").contains("goal_extracted(\"extracted\")");
	}

	@Test
	void theSingleStepSpecRendersWithItsGoalOffTheOutputType() throws Exception {
		String mermaid = new SpecDiagramRenderer().render(SampleAgentSpecs.singleStep());

		assertThat(mermaid).startsWith("flowchart LR");
		assertThat(mermaid).contains("agent_trivial(\"trivial\")");
		assertThat(mermaid).contains("step_say(\"say\")");
		assertThat(mermaid).contains("goal_done(\"done\")");
		assertThat(mermaid).contains("type_com_embabel_agent_spec_model_BackgroundMessage --> goal_done");
	}

}
