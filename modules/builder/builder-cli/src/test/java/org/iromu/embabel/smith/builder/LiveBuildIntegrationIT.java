/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.embabel.agent.api.common.Ai;
import com.embabel.agent.core.AgentPlatform;
import org.iromu.embabel.smith.builder.core.AgentSpecGenerators;
import org.iromu.embabel.smith.builder.core.BuilderAgent;
import org.iromu.embabel.smith.builder.core.CompiledDraft;
import org.iromu.embabel.smith.builder.core.GenerationTechnique;
import org.iromu.embabel.smith.builder.core.SingleShotMultiAgentSpecGenerator;
import org.iromu.embabel.smith.builder.eval.AgentSpecInvokerFactory;
import org.iromu.embabel.smith.builder.eval.AiPromptRewriter;
import org.iromu.embabel.smith.builder.eval.EvalTask;
import org.iromu.embabel.smith.builder.publish.PublishTarget;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

// The embabel technique is asserted at the generation seam only: its spec requirement claims compilation, not a published spec.
@SpringBootTest
@Tag("live")
@EnabledIfEnvironmentVariable(named = "OPENAI_CUSTOM_BASE_URL", matches = ".+")
class LiveBuildIntegrationIT {

	private static final String DESCRIPTION = "explain how a coffee machine works";

	@Autowired
	Ai ai;

	@Autowired
	AgentPlatform platform;

	@Test
	void singleShotBuildPublishesAValidSpec(@TempDir Path library) throws Exception {
		BuildResult result = service(library).build(DESCRIPTION, PublishTarget.parse("folder:" + library),
				BuildOptions.defaults());

		System.out.print(result.report());
		assertThat(result.isBuilt()).as(() -> result.report()).isTrue();
		assertThat(result.recommendation()).as("the build weighed both candidates").isNotNull();
		assertThat(result.recommendation().single().score()).as("the spec was scored").isNotNull();
		Path published = Path.of(result.published().location());
		// Whatever the build recommended is what landed: a spec, or a process of specs.
		assertThat(Files.isRegularFile(published.resolve("manifest.yml"))
				|| Files.isRegularFile(published.resolve("agents.yml")))
			.isTrue();
		assertThat(published.resolve("lifecycle.yml")).isRegularFile();
	}

	// The NL compiler returns its actions with no intermediate types, so synthesizing
	// them would publish types with names but no properties.
	@Test
	void embabelTechniqueCompilesTheDescriptionToTheSharedFormat() {
		CompiledDraft draft = AgentSpecGenerators.production(this.ai, this.platform)
			.get(GenerationTechnique.EMBABEL)
			.generate(DESCRIPTION);

		assertThat(draft.agentName()).isNotBlank();
		assertThat(draft.spec().steps()).isNotEmpty();
		assertThat(draft.spec().goal()).isNotNull();
		assertThat(draft.spec().goal().isExported()).isTrue();
		draft.spec().steps().forEach((step) -> {
			assertThat(step.name()).isNotBlank();
			assertThat(step.outputTypeName()).isNotBlank();
		});
	}

	private BuilderService service(Path library) throws Exception {
		Path scratch = Files.createTempDirectory("embabel-smith-live-scratch-");
		BuilderAgent agent = new BuilderAgent(AgentSpecGenerators.production(this.ai, this.platform),
				scratch.toString());
		// The wiring the CLI builds with, so the live run exercises the dual-candidate
		// pipeline rather than a configuration no product path uses.
		AgentSpecInvokerFactory invokers = new AgentSpecInvokerFactory(this.platform);
		return new BuilderService(agent, invokers, invokers, new SingleShotMultiAgentSpecGenerator(this.ai),
				new AiPromptRewriter(this.ai),
				List.of(new EvalTask("runs-and-produces-output", "Describe your use case.", "")));
	}

}
