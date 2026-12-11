/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.selfimprove.process;

import java.util.stream.Stream;

import com.embabel.agent.api.common.Ai;
import org.iromu.embabel.smith.builder.core.AgentsPackDraft;
import org.iromu.embabel.smith.builder.core.SingleShotAgentsPackGenerator;
import org.iromu.embabel.smith.selfimprove.SelfImproveApp;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("live")
@EnabledIfEnvironmentVariable(named = "OPENAI_CUSTOM_BASE_URL", matches = ".+")
class SelfProcessGenerationLiveIT {

	private static ConfigurableApplicationContext context;

	private static AgentsPackDraft draft;

	@BeforeAll
	static void generateAMultiAgentProcessFromTheSelfDescription() {
		context = new SpringApplicationBuilder(SelfImproveApp.class).web(WebApplicationType.NONE)
			.bannerMode(Banner.Mode.OFF)
			.run();
		// The product's own generator with the product's own bundled prompt: single-shot,
		// the technique docs/08-builder.md records as the only multi-agent one worth
		// running.
		Ai ai = context.getBean(Ai.class);
		draft = new SingleShotAgentsPackGenerator(ai).generateAgentsPack(SelfDescription.text());
		System.out.println("poc-27 5.1: generated process '" + draft.processName() + "' with "
				+ draft.process().agents().size() + " agent specs from " + SelfDescription.RESOURCE);
	}

	@AfterAll
	static void stopTheEndpoint() {
		if (context != null) {
			context.close();
		}
	}

	@Test
	void theSelfDescriptionGeneratesAtLeastTwoAgentSpecs() {
		assertThat(draft.process().agents()).as(() -> draft.processName()).hasSizeGreaterThanOrEqualTo(2);
		draft.process()
			.agents()
			.forEach((agent) -> assertThat(agent.steps())
				.as("agent '" + agent.name() + "' declares no step, so it hands nothing to anyone")
				.isNotEmpty());
		assertThat(draft.process().finalOutputType()).as("no final deliverable to hand to the runtime").isNotBlank();
		draft.process()
			.agents()
			.forEach((agent) -> assertThat(agent.name()).as("an unnamed pack cannot be a directory").isNotBlank());
	}

	@Test
	void theGeneratedProcessIsMeasuredAgainstThePipelineTheBuilderRuns() {
		BuilderPipelineStages.Coverage coverage = BuilderPipelineStages.coverage(draft.process());
		// The record task 5.3 asks for, in the surefire report beside the assertion.
		System.out
			.println("poc-27 5.3: stages named " + coverage.named() + "; generation dropped " + coverage.dropped());

		// A partition of the eight documented stages, so a stage can be neither lost nor
		// invented by the check itself, and at least one named: a process that names none
		// of them does not describe this pipeline, whatever else it describes.
		assertThat(Stream.concat(coverage.named().stream(), coverage.dropped().stream()).toList())
			.containsExactlyInAnyOrderElementsOf(BuilderPipelineStages.ids());
		assertThat(coverage.named()).as(() -> "dropped " + coverage.dropped()).isNotEmpty();
	}

}
