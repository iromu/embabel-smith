/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import com.embabel.agent.api.common.Ai;
import com.embabel.agent.core.AgentPlatform;
import org.iromu.embabel.smith.builder.blueprint.BlueprintLoader;
import org.iromu.embabel.smith.builder.core.AgentSpecGenerators;
import org.iromu.embabel.smith.builder.core.AiSpecPromptCaller;
import org.iromu.embabel.smith.builder.core.BuildTarget;
import org.iromu.embabel.smith.builder.core.BuilderAgent;
import org.iromu.embabel.smith.builder.core.GenerationTechnique;
import org.iromu.embabel.smith.builder.core.SingleShotMultiAgentSpecGenerator;
import org.iromu.embabel.smith.builder.eval.AgentSpecInvokerFactory;
import org.iromu.embabel.smith.builder.eval.AiPromptRewriter;
import org.iromu.embabel.smith.builder.eval.EvalTask;
import org.iromu.embabel.smith.builder.publish.PublishTarget;
import org.iromu.embabel.smith.builder.skill.EvalSuite;
import org.iromu.embabel.smith.builder.skill.SkillBuildResult;
import org.iromu.embabel.smith.builder.skill.SkillBuilderService;
import org.iromu.embabel.smith.specformat.io.AgentSpecReader;
import org.iromu.embabel.smith.specformat.model.AgentSpec;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

// Assertions are about shape, not content: model-written text varies run to run, and that variance is this repo's known live-test failure.
@SpringBootTest
@Tag("live")
@EnabledIfEnvironmentVariable(named = "OPENAI_CUSTOM_BASE_URL", matches = ".+")
class LiveExampleBuildIT {

	/**
	 * The fixture directory, resolved the way the module's other fixture tests resolve
	 * theirs — from the module working directory, not the classloader.
	 */
	private static final Path BLUEPRINT = Path.of("src/test/resources/blueprints/parcel-claims");

	/** The terminal deliverable the fixture names twice in its own words. */
	private static final String DELIVERABLE = "ClaimDecision";

	@Autowired
	Ai ai;

	@Autowired
	AgentPlatform platform;

	@Test
	void smallBlueprintBuildsASpecWhoseDeliverableIsTheOneTheBlueprintNames(@TempDir Path library) throws Exception {
		BuildResult result = service(library).build(description(), PublishTarget.parse("folder:" + library),
				BuildOptions.defaults());

		assertThat(result.isBuilt()).as(() -> result.report()).isTrue();
		Path published = Path.of(result.published().location());
		AgentSpec spec = new AgentSpecReader().read(published);

		assertThat(spec.goal().outputTypeName()).as(() -> result.report()).endsWith(DELIVERABLE);
		assertThat(spec.steps()).as(() -> result.report()).hasSizeGreaterThanOrEqualTo(2);
		spec.steps().forEach((step) -> assertThat(step.outputTypeName()).as(() -> result.report()).isNotBlank());

		assertThat(published.resolve("manifest.yml")).as(() -> result.report()).isRegularFile();
		assertThat(published.resolve("goal.yml")).as(() -> result.report()).isRegularFile();
		assertThat(published.resolve("lifecycle.yml")).as(() -> result.report()).isRegularFile();
		// Asserted on the read-back spec rather than on a directory listing: the writer
		// drops a .gitkeep into an empty types/, so a listing passes on a spec that
		// declares nothing. The steps are already asserted above.
		assertThat(spec.types()).as("the spec declares types under types/").isNotEmpty();
	}

	@Test
	void smallBlueprintBuildsASkillThatPassesItsOwnShapeContract(@TempDir Path library) throws Exception {
		// maxRefine 0: this asserts the published shape, not the lift gate, and each
		// refinement round is paid for in model calls. minLift 0.0 is the product default
		// — any lift that beats the baseline publishes — so the gate is left as the
		// product runs it rather than loosened for the test.
		BuildOptions options = new BuildOptions(0, BuildOptions.DEFAULT_SCORE_GATE, false, false,
				GenerationTechnique.SINGLE_SHOT, BuildTarget.SKILL, 0.0);
		// The wiring BuildCommand.newSkillService() builds with, so the live run
		// exercises
		// the product's skill pipeline rather than a configuration no product path uses.
		SkillBuildResult result = new SkillBuilderService(new AiSpecPromptCaller(this.ai)).build(description(),
				PublishTarget.parse("folder:" + library), options);

		assertThat(result.isBuilt()).as(() -> result.report()).isTrue();
		List<Path> evals = filesNamed(library, "evals.json");
		assertThat(filesNamed(library, "SKILL.md")).as(() -> result.report()).hasSize(1);
		assertThat(evals).as(() -> result.report()).hasSize(1);

		// Published beside the SKILL.md so the lift stays reproducible; assert it has
		// something to reproduce.
		EvalSuite suite = EvalSuite.parse(Files.readString(evals.get(0)));
		assertThat(suite.evals()).as(() -> result.report()).isNotEmpty();
	}

	// Asserted before the model call so a broken fixture fails as a fixture failure, not
	// a build failure.
	private static String description() {
		String description = new BlueprintLoader().resolve(null, BLUEPRINT.toString());
		assertThat(description).as("the blueprint under %s assembles to a description", BLUEPRINT).isNotBlank();
		return description;
	}

	private BuilderService service(Path library) throws Exception {
		Path scratch = Files.createTempDirectory("embabel-smith-example-scratch-");
		BuilderAgent agent = new BuilderAgent(AgentSpecGenerators.production(this.ai, this.platform),
				scratch.toString());
		// The wiring the CLI builds with, so the live run exercises the dual-candidate
		// pipeline rather than a configuration no product path uses.
		AgentSpecInvokerFactory invokers = new AgentSpecInvokerFactory(this.platform);
		return new BuilderService(agent, invokers, invokers, new SingleShotMultiAgentSpecGenerator(this.ai),
				new AiPromptRewriter(this.ai),
				List.of(new EvalTask("runs-and-produces-output", "Describe your use case.", "")));
	}

	private static List<Path> filesNamed(Path root, String fileName) throws IOException {
		try (Stream<Path> walk = Files.walk(root)) {
			return walk.filter(Files::isRegularFile)
				.filter((file) -> fileName.equals(file.getFileName().toString()))
				.toList();
		}
	}

}
